package dev.hiore.testmod;

import dev.hiore.adapter262.HiOreHost;
import dev.hiore.api.SceneSize;
import dev.hiore.components.KeyCodes;
import dev.hiore.components.OreToggle;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.scene.SceneBuilder;
import dev.hiore.theme.OreTokens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Engine;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;
import org.graalvm.polyglot.io.IOAccess;

import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class VueProbeScreen extends Screen {
    private static final boolean MANUAL = Boolean.getBoolean("hiore.vueManual");
    private static final boolean SFC = Boolean.getBoolean("hiore.vueSfc");
    private static final boolean HUB = Boolean.getBoolean("hiore.vueHub");
    private static final boolean AOT = Boolean.getBoolean("hiore.vueAot");
    private Object aotInstance;
    private dev.hiore.theme.OreTheme aotTheme;
    private java.lang.reflect.Method aotSync;
    private VueFormProbe form;
    private VueHubProbe hub;
    private boolean capturedPinned;
    private int hubFrames;
    private int pinnedFrameMark = -1;
    private int finalFrameMark = -1;
    private boolean hubVerified;
    private Process watcher;
    private final java.util.concurrent.atomic.AtomicReference<String> pendingSource =
            new java.util.concurrent.atomic.AtomicReference<>();
    private String activeSource;
    private Path fixture;
    private String original;
    private int stage;
    private int timeout;
    private static int manualPage;
    private boolean capturedPreview;
    private boolean capturedLong;
    private boolean loggedInitialLayout;
    private boolean pendingLayoutLog;
    private static final int SIZE = 1000;
    private static final int STRIDE = 64;
    private enum Mode { FULL, PARENT, ROW, BATCH, REPLAY, SUBSCRIBE, KEYED, WINDOW, PAIRS, REOPEN }
    private final VuePairsProbe.Press pending;
    private VuePairsProbe pairs;
    private static final int CAPACITY = 16;
    private boolean[] model;
    private int first;
    private int generation;
    private int lastPatch = -1;
    private static final int CYCLES = Mode.values().length;
    private Mode mode;
    private int batches;
    private boolean subscribed;
    private static final int WARMUP = 10;
    private static final List<WeakReference<Context>> CLOSED = new ArrayList<>();
    private static Engine engine;
    private static Source script;

    private final long[] samples = new long[100];
    private final long[] baseline = new long[samples.length];
    private HiOreHost host;
    private OreToggle[] nodes;
    private Context context;
    private Value app;
    private Value change;
    private int patches;
    private int step = -WARMUP;
    private long gcStart;

    public VueProbeScreen() {
        this(null);
    }

    private VueProbeScreen(VuePairsProbe.Press pending) {
        super(Component.literal("HiOre Vue Probe"));
        this.pending = pending;
    }

    private static String read(String name) {
        try (InputStream in = VueProbeScreen.class.getResourceAsStream("/hiore-probe/" + name)) {
            if (in == null) throw new IllegalStateException(name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException error) {
            throw new IllegalStateException(name, error);
        }
    }

    private static Source bundle(String preset) {
        StringBuilder js = new StringBuilder("(()=>{const modules={}, require=n=>modules[n];\n");
        for (String name : List.of("shared", "reactivity", "runtime-core")) {
            js.append("{const module={exports:{}}; (function(exports,module,require){\n")
                    .append(read(name + ".cjs.prod.js"))
                    .append("\n})(module.exports,module,require); modules['@vue/")
                    .append(name).append("']=module.exports;}\n");
        }
        if (SFC) {
            return Source.create("js", js.append("return (").append(read("form.js"))
                    .append(")(require('@vue/runtime-core'),").append(preset).append(")})()").toString());
        }
        if (HUB) {
            return Source.create("js", js.append("const _mount = (").append(read("hub.js"))
                    .append("); return (initialJson, host) => _mount(require('@vue/runtime-core'),")
                    .append(preset).append(",{initialJson, host},host)})()").toString());
        }
        js.append("const module = {};\n").append(read("pairs.cjs"))
                .append("\nreturn {pairs:page=>module.exports(require('@vue/runtime-core'),page),bench:")
                .append(read("probe.js")).append("\n}})()");
        return Source.create("js", js.toString());
    }

    @Override
    protected void init() {
        if (host != null) return;
        try {
            if (AOT) {
                try {
                    initAot();
                } catch (Exception error) {
                    throw new IllegalStateException("AOT init failed", error);
                }
                return;
            }
            if (SFC) {
                engine = Engine.create("js");
                context = newContext();
                activeSource = read("preset.js");
                app = context.eval(bundle(activeSource));
                form = new VueFormProbe(app);
                host = HiOreHost.mount(this, form.scene(), form.theme());
                form.bind(host.scene().root(), host.scene().root().children());
                if (System.getProperty("hiore.vueCompiler") != null) watch();
                return;
            }
            if (HUB) {
                net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterForeground(this)
                        .register((screen, extractor, mouseX, mouseY, delta) -> hubFrames++);
                engine = Engine.create("js");
                context = newContext();
                hub = new VueHubProbe(System.getProperty("hiore.shot") == null, this::onClose);
                host = HiOreHost.mount(this, hub.scene(), hub.theme());
                hub.bind(host.scene().root());
                Value mountHub = context.eval(bundle(read("modhub.js")));
                app = mountHub.execute(hub.initialJson(), hub);
                hub.afterMount(app);
                host.setTheme(hub.theme());
                return;
            }
            long start = System.nanoTime();
            var scene = SceneBuilder.create(SceneSize.MEDIUM);
            mode = MANUAL ? Mode.PAIRS : Mode.values()[CLOSED.size()];
            if (mode == Mode.PAIRS || mode == Mode.REOPEN) {
                pairs = new VuePairsProbe(SIZE, MANUAL ? ++manualPage : CLOSED.size() + 1, MANUAL);
            }
            int slots = pairs != null ? 0 : mode == Mode.WINDOW ? CAPACITY : SIZE;
            if (mode == Mode.WINDOW) model = new boolean[SIZE];
            for (int i = 0; i < slots; i++) {
                if (i == 0 && mode != Mode.WINDOW) scene.toggle(false, value -> change.executeVoid(value));
                else scene.toggle(false);
            }
            host = HiOreHost.mount(this, pairs == null ? scene.build() : pairs.scene(), OreTokens.MODERN);
            nodes = host.scene().root().children().stream().filter(OreToggle.class::isInstance)
                    .map(OreToggle.class::cast).toArray(OreToggle[]::new);
            if (nodes.length != slots) throw new IllegalStateException("native count " + nodes.length);
            long nativeEnd = System.nanoTime();
            if (engine == null) {
                engine = Engine.create("js");
                script = bundle(null);
            }
            long prepared = System.nanoTime();
            context = newContext();
            context.getBindings("js").putMember("bridge", this);
            long ready = System.nanoTime();
            Value mount = context.eval(script);
            if (pairs != null) {
                app = mount.invokeMember("pairs", pairs.page());
                return;
            }
            long loaded = System.nanoTime();
            app = mount.invokeMember("bench", SIZE, mode.name(), slots);
            change = app.getMember("change");
            if (mode == Mode.WINDOW) bindWindow(0);
            long mounted = System.nanoTime();
            verify(false, slots);
            if (mode == Mode.SUBSCRIBE || mode == Mode.KEYED) {
                app.invokeMember("subscribeAll", STRIDE);
                subscribed = true;
            }
            System.out.printf(Locale.ROOT, "[Vue] cycle=%d native=%.3f engineBundle=%.3f context=%.3f "
                    + "eval=%.3f mount=%.3f totalMs=%.3f%n", CLOSED.size() + 1, (nativeEnd-start)/1e6,
                    (prepared-nativeEnd)/1e6, (ready-prepared)/1e6, (loaded-ready)/1e6,
                    (mounted-loaded)/1e6, (mounted-start)/1e6);
        } catch (RuntimeException | Error failure) {
            release();
            throw failure;
        }
    }

    private void watch() {
        try {
            Path source = Path.of(System.getProperty("hiore.vueSource"));
            if (System.getProperty("hiore.shot") != null) {
                original = Files.readString(source);
                fixture = Files.createTempDirectory("hiore-preview-").resolve(source.getFileName());
                Files.writeString(fixture, original);
                source = fixture;
            }
            var process = new ProcessBuilder("node", System.getProperty("hiore.vueCompiler"),
                    "--watch", source.toString())
                    .redirectError(ProcessBuilder.Redirect.INHERIT).start();
            watcher = process;
            Thread.startVirtualThread(() -> {
                try (var reader = process.inputReader(StandardCharsets.UTF_8)) {
                    String line;
                    while ((line = reader.readLine()) != null) pendingSource.set(line);
                } catch (IOException error) {
                    if (process.isAlive()) System.err.println("[Vue] " + error);
                }
            });
        } catch (IOException error) {
            throw new IllegalStateException("Cannot start Vue compiler", error);
        }
    }

    private void testEdit(String result) {
        if (fixture == null) return;
        String expected = switch (stage) {
            case 0 -> "current";
            case 1 -> "compile";
            case 2, 3, 4 -> "updated";
            default -> throw new IllegalStateException("unexpected preview update");
        };
        if (!expected.equals(result)) throw new IllegalStateException("preview expected " + expected + " got " + result);
        String text = switch (++stage) {
            case 1 -> original.replace("<input ", "<input typo=\"x\" ");
            case 2 -> original.replace("<input ", "<div direction=\"column\"><input ")
                    .replace("v-model=\"name\"", ":value=\"name\" @input=\"name = $event\"")
                    .replace("v-model=\"enabled\"", ":value=\"enabled\" @change=\"enabled = $event\"")
                    .replaceFirst("(<input [^>]*>)", "$1</div>")
                    .replace("direction=\"row\"", "direction=\"column\"").replace("</form>", "<label>Extra</label></form>");
            case 3 -> original;
            case 4 -> original.replaceFirst("<form[^>]*>", "<form theme=\""
                    + (System.getProperty("hiore.shot").startsWith("ore") ? "ore" : "soft") + "\">")
                    .replaceFirst("(<label role=\"title\">)[^<]*</label>", "$1实时预览</label><label>动态插入</label>");
            default -> null;
        };
        try {
            if (text != null) Files.writeString(fixture, text);
        } catch (IOException error) {
            throw new IllegalStateException(error);
        }
    }

    private int previewRevision;
    private int previewAttempt;

    private static String stripFileMeta(String source) {
        return source.replaceFirst("(?m)^__c\\.__hioreFile = .*;$", "__c.__hioreFile = \"\";");
    }

    private void logLayout() {
        System.out.println("[Vue] " + form.layoutReportJson(
                host.scene().tree(), previewRevision, dev.hiore.adapter262.OreGuiScale.scale()));
    }

    private void status(String state) {
        System.out.printf(Locale.ROOT, "[Vue] {\"protocol\":\"hiore.live/1\",\"state\":\"%s\","
                + "\"attempt\":%d,\"revision\":%d,\"controls\":%d,\"theme\":\"%s\"}%n",
                state, previewAttempt, previewRevision, form.controlCount(),
                app.getMember("theme").asString());
    }

    private void refresh() {
        String line = pendingSource.getAndSet(null);
        if (line == null) return;
        previewAttempt++;
        if (!line.startsWith("JS ")) {
            status("compile_error");
            System.err.println("[Vue] " + line);
            testEdit("compile");
            return;
        }
        String source = new String(java.util.Base64.getDecoder().decode(line.substring(3)), StandardCharsets.UTF_8);
        if (stripFileMeta(source).equals(stripFileMeta(activeSource))) {
            status("current");
            testEdit("current");
            return;
        }
        Context next = newContext();
        Value candidate;
        try {
            candidate = next.eval(bundle(source));
            form = form.replace(candidate, host.scene().tree());
            host.setTheme(form.theme());
        } catch (RuntimeException error) {
            next.close(true);
            System.err.println("[Vue] preview rejected: " + error.getMessage());
            status("runtime_error");
            testEdit("runtime");
            return;
        }
        Context oldContext = context;
        Value oldApp = app;
        app = candidate;
        activeSource = source;
        context = next;
        try {
            oldApp.invokeMember("close");
        } catch (RuntimeException error) {
            System.err.println("[Vue] preview cleanup: " + error.getMessage());
        } finally {
            oldContext.close(true);
        }
        previewRevision++;
        status("updated");
        pendingLayoutLog = true;
        testEdit("updated");
    }

    private static Context newContext() {
        return Context.newBuilder("js").engine(engine).allowHostAccess(HostAccess.EXPLICIT)
                .allowHostClassLookup(name -> false).allowIO(IOAccess.NONE)
                .allowCreateThread(false).allowNativeAccess(false).build();
    }

    @HostAccess.Export
    public void patch(int id, boolean value) {
        int expected = subscribed ? patches * STRIDE : patches;
        if (mode == Mode.WINDOW ? id <= lastPatch : id != expected) {
            throw new IllegalStateException("unexpected patch " + id);
        }
        lastPatch = id;
        patches++;
        nodes[id].setOn(value);
    }

    @HostAccess.Export
    public void batch(String bits) {
        if (mode != Mode.BATCH || bits.length() != SIZE || ++batches != 1) {
            throw new IllegalStateException("invalid batch");
        }
        for (int i = 0; i < SIZE; i++) {
            char bit = bits.charAt(i);
            if (bit != '0' && bit != '1') throw new IllegalArgumentException("invalid bit");
            patch(i, bit == '1');
        }
    }

    private void verify(boolean expected, int count) {
        app.invokeMember("verifyCycle", count);
        if (batches != (mode == Mode.BATCH ? 1 : 0)) throw new IllegalStateException("batch count");
        batches = 0;
        if (patches != count) throw new IllegalStateException("patch count " + patches);
        for (int i = 0; i < nodes.length; i++) {
            boolean selected = subscribed ? i % STRIDE == 0 : i < count;
            boolean target = model == null ? selected && expected : model[first + i];
            if (nodes[i].isOn() != target) throw new IllegalStateException("stale native state " + i);
        }
        patches = 0;
        lastPatch = -1;
    }

    private void bindWindow(int start) {
        host.scene().tree().clearFocus();
        first = start;
        int token = app.invokeMember("seek", start).asInt();
        generation = token;
        for (int i = 0; i < nodes.length; i++) {
            int key = start + i;
            OreToggle node = nodes[i];
            node.setEnabled(false);
            node.setOnChanged(value -> {
                if (app != null && token == generation && !app.invokeMember("input", token, key, value).asBoolean()) {
                    throw new IllegalStateException("rejected active binding");
                }
            });
            node.setEnabled(true);
        }
    }

    private long scrollWindow() {
        var tree = host.scene().tree();
        if (step == -WARMUP) {
            tree.dispatch(new InputEvent(IInputEvent.Kind.KEY_DOWN, 0, 0, KeyCodes.TAB, 0, 0));
            if (tree.focused() == null) throw new IllegalStateException("missing tab focus");
            if (!nodes[0].keyPressed(KeyCodes.SPACE, 0)) throw new IllegalStateException("input");
            model[0] = true;
            verify(false, 1);
        }
        int start = switch ((step + WARMUP) % 4) {
            case 0 -> 1;
            case 1 -> SIZE - CAPACITY;
            case 2 -> SIZE - CAPACITY - 1;
            default -> 0;
        };
        int changes = 0;
        for (int i = 0; i < CAPACITY; i++) {
            if (nodes[i].isOn() != model[start + i]) changes++;
        }
        int old = generation;
        long begin = System.nanoTime();
        bindWindow(start);
        long elapsed = System.nanoTime() - begin;
        if (tree.focused() != null || app.invokeMember("input", old, start, true).asBoolean()) {
            throw new IllegalStateException("stale binding");
        }
        verify(false, changes);
        int slot = (step + WARMUP) % CAPACITY;
        int key = start + slot;
        model[key] = !model[key];
        if (!app.invokeMember("input", generation, key, model[key]).asBoolean()) {
            throw new IllegalStateException("missing input");
        }
        verify(false, 1);
        return elapsed;
    }

    private static long collections() {
        return ManagementFactory.getGarbageCollectorMXBeans().stream()
                .mapToLong(bean -> Math.max(0, bean.getCollectionCount())).sum();
    }

    private void initAot() throws Exception {
        net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterForeground(this)
                .register((screen, extractor, mouseX, mouseY, delta) -> hubFrames++);
        String className = System.getProperty("hiore.vueAotClass", "dev.hiore.testmod.generated.ModHubAotScene");
        boolean sample = Boolean.getBoolean("hiore.vueAotSample");
        List<AotItem> sampleItems = new ArrayList<>();
        java.util.Set<String> sampleFavs = new java.util.HashSet<>();
        if (sample) {
            sampleItems.add(new AotItem("faithful-32x", "Faithful 32x", true));
            sampleItems.add(new AotItem("hiore-dark-pack", "HiOre 暗色材质包", true));
            sampleItems.add(new AotItem("classic-sound", "Classic 音效包", true));
            sampleItems.add(new AotItem("legacy-shader", "Legacy 光影包", false));
            sampleFavs.add("hiore-dark-pack");
        }
        Class<?> cls = Class.forName(className);
        java.lang.reflect.Constructor<?> ctor = null;
        Object aotObj = null;
        for (var candidate : cls.getConstructors()) {
            if (candidate.getParameterCount() == 0) {
                ctor = candidate;
                aotObj = ctor.newInstance();
                break;
            }
        }
        if (aotObj == null) {
            for (var candidate : cls.getConstructors()) {
                if (candidate.getParameterCount() == 2
                        && candidate.getParameterTypes()[0] == String.class
                        && candidate.getParameterTypes()[1].isInterface()) {
                    ctor = candidate;
                    Class<?> hostIface = ctor.getParameterTypes()[1];
                    Object proxy = java.lang.reflect.Proxy.newProxyInstance(
                            cls.getClassLoader(),
                            new Class<?>[] { hostIface },
                            (obj, method, args) -> switch (method.getName()) {
                                case "toggleFavorite" -> {
                                    String id = String.valueOf(args[0]);
                                    if (sample) {
                                        if (!sampleFavs.remove(id)) sampleFavs.add(id);
                                    } else {
                                        dev.hiore.adapter262.HiOreModCatalog.toggleFavorite(id);
                                    }
                                    yield aotSnapshotJson(sample, sampleItems, sampleFavs);
                                }
                                case "openMod" -> {
                                    String id = String.valueOf(args[0]);
                                    if (sample) {
                                        yield sampleItems.stream().anyMatch(it -> it.id().equals(id) && it.canOpen());
                                    }
                                    yield dev.hiore.adapter262.HiOreModCatalog.open(id);
                                }
                                case "closeHub" -> {
                                    onClose();
                                    yield null;
                                }
                                default -> defaultProxyReturn(method.getReturnType());
                            });
                    String initialJson = aotSnapshotJson(sample, sampleItems, sampleFavs);
                    aotObj = ctor.newInstance(initialJson, proxy);
                    break;
                }
            }
        }
        if (aotObj == null) {
            for (var candidate : cls.getConstructors()) {
                if (candidate.getParameterCount() == 1 && candidate.getParameterTypes()[0].isInterface()) {
                    ctor = candidate;
                    Class<?> hostIface = ctor.getParameterTypes()[0];
                    Object proxy = java.lang.reflect.Proxy.newProxyInstance(
                            cls.getClassLoader(),
                            new Class<?>[] { hostIface },
                            (obj, method, args) -> defaultProxyReturn(method.getReturnType()));
                    aotObj = ctor.newInstance(proxy);
                    break;
                }
            }
        }
        if (aotObj == null) {
            throw new IllegalStateException("No supported constructor (0-arg, Host, or (String, Host)) on " + className);
        }
        aotInstance = aotObj;
        aotSync = cls.getMethod("sync", dev.hiore.components.ComponentTree.class);
        var scene = (dev.hiore.components.scene.SceneModel) cls.getMethod("scene").invoke(aotInstance);
        var theme = (dev.hiore.theme.OreTheme) cls.getMethod("theme").invoke(aotInstance);
        String themeOverride = System.getProperty("hiore.vueAotTheme", "");
        if ("modern".equalsIgnoreCase(themeOverride)) {
            theme = OreTokens.MODERN;
        } else if ("soft".equalsIgnoreCase(themeOverride)) {
            theme = OreTokens.SOFT;
        } else if ("ore".equalsIgnoreCase(themeOverride)) {
            theme = OreTokens.DARK;
        }
        aotTheme = theme;
        host = HiOreHost.mount(this, scene, theme);
        System.out.printf(Locale.ROOT, "[AOT] mounted %s sample=%s theme=%s graalLoaded=false%n",
                className, sample, themeOverride.isEmpty() ? "default" : themeOverride);
    }

    private static Object defaultProxyReturn(Class<?> rt) {
        if (rt == void.class || rt == Void.class) return null;
        if (rt == boolean.class || rt == Boolean.class) return true;
        if (rt == int.class || rt == Integer.class) return 0;
        if (rt == float.class || rt == Float.class) return 0f;
        if (rt == double.class || rt == Double.class) return 0d;
        if (rt == String.class) return "";
        return null;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        // F6 (GLFW 295) cycles Ore -> Modern -> Soft during zero-GraalJS AOT preview.
        if (AOT && host != null && event.key() == 295) {
            dev.hiore.theme.OreTheme cur = aotTheme != null ? aotTheme : OreTokens.DARK;
            dev.hiore.theme.OreTheme next = cur == OreTokens.DARK ? OreTokens.MODERN
                    : cur == OreTokens.MODERN ? OreTokens.SOFT : OreTokens.DARK;
            aotTheme = next;
            host.setTheme(next);
            System.out.println("[AOT] theme switched -> " + (next == OreTokens.DARK ? "ore"
                    : next == OreTokens.MODERN ? "modern" : "soft"));
            return true;
        }
        return super.keyPressed(event);
    }

    private record AotItem(String id, String name, boolean canOpen) {
    }

    private static String aotSnapshotJson(boolean sample, List<AotItem> sampleItems, java.util.Set<String> sampleFavs) {
        List<String[]> rows = new ArrayList<>();
        if (sample) {
            List<AotItem> sorted = new ArrayList<>(sampleItems);
            sorted.sort(java.util.Comparator
                    .comparing((AotItem it) -> sampleFavs.contains(it.id())).reversed()
                    .thenComparing(AotItem::name, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(AotItem::id));
            for (AotItem it : sorted) {
                rows.add(new String[] { it.id(), it.name(), it.canOpen() ? "可启用  >" : "暂不可用",
                        String.valueOf(sampleFavs.contains(it.id())), String.valueOf(it.canOpen()) });
            }
        } else {
            for (var item : dev.hiore.adapter262.HiOreModCatalog.entries()) {
                rows.add(new String[] { item.id(), item.displayName(),
                        item.canOpen() ? "打开界面  >" : "未提供入口",
                        String.valueOf(item.favorite()), String.valueOf(item.canOpen()) });
            }
        }
        StringBuilder sb = new StringBuilder(256).append('[');
        for (int i = 0; i < rows.size(); i++) {
            if (i > 0) sb.append(',');
            String[] r = rows.get(i);
            sb.append("{\"id\":").append(VueLayoutInspector.json(r[0]))
                    .append(",\"name\":").append(VueLayoutInspector.json(r[1]))
                    .append(",\"detail\":").append(VueLayoutInspector.json(r[2]))
                    .append(",\"favorite\":").append(r[3])
                    .append(",\"canOpen\":").append(r[4])
                    .append('}');
        }
        return sb.append(']').toString();
    }

    @Override
    public void tick() {
        if (AOT) {
            try {
                if (aotSync != null && aotInstance != null && host != null) {
                    aotSync.invoke(aotInstance, host.scene().tree());
                }
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("AOT sync failed", error);
            }
            String shot = System.getProperty("hiore.shot");
            if (shot != null && !capturedPreview && hubFrames >= 3) {
                capturedPreview = true;
                Minecraft client = Minecraft.getInstance();
                net.minecraft.client.Screenshot.grab(client.gameDirectory, shot,
                        client.gameRenderer.mainRenderTarget(), 1,
                        message -> {
                            System.out.println("[AOT] shot: " + message);
                            client.execute(client::stop);
                        });
            }
            return;
        }
        if (HUB) {
            hub.sync(host.scene().tree());
            if (!loggedInitialLayout && host.scene().tree().root().bounds().width() > 0f) {
                loggedInitialLayout = true;
                System.out.println("[Vue] " + hub.layoutReportJson(
                        host.scene().tree(), dev.hiore.adapter262.OreGuiScale.scale()));
            }
            String shot = System.getProperty("hiore.shot");
            if (shot != null && !capturedPinned && hub.pinnedShotReady()) {
                if (pinnedFrameMark < 0) pinnedFrameMark = hubFrames;
                if (hubFrames >= pinnedFrameMark + 2) {
                    capturedPinned = true;
                    System.out.println("[Vue] " + hub.layoutReportJson(
                            host.scene().tree(), dev.hiore.adapter262.OreGuiScale.scale()));
                    Minecraft client = Minecraft.getInstance();
                    net.minecraft.client.Screenshot.grab(client.gameDirectory, "pinned-" + shot,
                            client.gameRenderer.mainRenderTarget(), 1,
                            message -> System.out.println("[Vue] pinned shot: " + message));
                }
                return;
            }
            if (shot != null && !hubVerified && hub.verify(host.scene().tree())) {
                hubVerified = true;
                finalFrameMark = hubFrames;
            }
            if (shot != null && hubVerified && !capturedPreview && hubFrames >= finalFrameMark + 2) {
                capturedPreview = true;
                System.out.println("[Vue] " + hub.layoutReportJson(
                        host.scene().tree(), dev.hiore.adapter262.OreGuiScale.scale()));
                Minecraft client = Minecraft.getInstance();
                net.minecraft.client.Screenshot.grab(client.gameDirectory, shot,
                        client.gameRenderer.mainRenderTarget(), 1,
                        message -> client.execute(client::stop));
            }
            return;
        }
        if (SFC) {
            if (watcher != null && fixture == null) refresh();
            form.sync(host.scene().tree());
            if (!loggedInitialLayout && host.scene().tree().root().bounds().width() > 0f) {
                loggedInitialLayout = true;
                logLayout();
            } else if (pendingLayoutLog) {
                pendingLayoutLog = false;
                logLayout();
            }
            String shot = System.getProperty("hiore.shot");
            if (shot != null && !capturedLong && form.longTextReady()) {
                capturedLong = true;
                logLayout();
                Minecraft client = Minecraft.getInstance();
                net.minecraft.client.Screenshot.grab(client.gameDirectory, "long-" + shot,
                        client.gameRenderer.mainRenderTarget(), 1,
                        message -> System.out.println("[Vue] long shot: " + message));
            }
            if (shot != null && !capturedPreview && (stage > 0 || form.verify(host.scene().tree(),
                    cp -> charTyped(new net.minecraft.client.input.CharacterEvent(cp))))) {
                if (fixture != null) {
                    if (++timeout > 400) throw new IllegalStateException("preview timeout " + stage);
                    if (stage < 5) {
                        if (stage == 4) form.verifyRemoved(host.scene().tree());
                        refresh();
                        return;
                    }
                    if (!form.verifyRefresh(host.scene().tree())) return;
                }
                capturedPreview = true;
                logLayout();
                Minecraft client = Minecraft.getInstance();
                net.minecraft.client.Screenshot.grab(client.gameDirectory, shot, client.gameRenderer.mainRenderTarget(),
                        1, message -> client.execute(client::stop));
            }
            return;
        }
        if (MANUAL) {
            if (pairs.preview(app)) {
                Minecraft.getInstance().gui.setScreen(new VueProbeScreen());
                return;
            }
            String shot = System.getProperty("hiore.shot");
            if (shot != null && !capturedPreview && pairs.checkPreview(host.scene().tree(), app)) {
                capturedPreview = true;
                System.out.println("[Vue] preview checks passed");
                Minecraft client = Minecraft.getInstance();
                net.minecraft.client.Screenshot.grab(client.gameDirectory, shot, client.gameRenderer.mainRenderTarget(),
                        1, message -> client.execute(client::stop));
            }
            return;
        }
        if (pairs != null) {
            if (pairs.tick(host.scene().tree(), app, pending)) {
                Minecraft.getInstance().gui.setScreen(mode == Mode.PAIRS
                        ? new VueProbeScreen(pairs.pending()) : new Finish());
            }
            return;
        }
        if (step == -WARMUP) reportHeap();
        if (step == 0) gcStart = collections();
        if (mode == Mode.WINDOW) {
            recordSample(scrollWindow(), 0);
            return;
        }
        int count = mode == Mode.PARENT || mode == Mode.ROW ? 1
                : subscribed ? Math.ceilDiv(SIZE, STRIDE) : SIZE;
        boolean expected = !nodes[0].isOn();
        long start = System.nanoTime();
        if (step == -WARMUP) {
            if (!nodes[0].keyPressed(KeyCodes.SPACE, 0)) throw new IllegalStateException("input");
        } else {
            change.executeVoid(expected);
        }
        long elapsed = System.nanoTime() - start;
        verify(expected, count);
        if (step == -WARMUP && mode == Mode.REPLAY) change = app.getMember("replay");
        if (step == -WARMUP) System.out.println("[Vue] firstKeyMs=" + elapsed / 1e6);

        // Flip twice to restore Vue state before the next tick.
        start = System.nanoTime();
        int stride = subscribed ? STRIDE : 1;
        for (int i = 0; i < count; i++) nodes[i * stride].setOn(!expected);
        long direct = System.nanoTime() - start;
        for (int i = 0; i < count; i++) nodes[i * stride].setOn(expected);
        recordSample(elapsed, direct);
    }

    private void recordSample(long elapsed, long direct) {
        if (step >= 0) {
            samples[step] = elapsed;
            baseline[step] = direct;
        }
        if (++step == samples.length) {
            Arrays.sort(samples);
            Arrays.sort(baseline);
            System.out.printf(Locale.ROOT, "[Vue] mode=%s updates=%d p50Ms=%.3f p95Ms=%.3f maxMs=%.3f "
                    + "javaP50Ms=%.4f javaP95Ms=%.4f gc=%d%n", mode, samples.length, samples[49]/1e6,
                    samples[94]/1e6, samples[99]/1e6, baseline[49]/1e6, baseline[94]/1e6, collections()-gcStart);
            Minecraft.getInstance().gui.setScreen(CLOSED.size() + 1 < CYCLES ? new VueProbeScreen() : new Finish());
        }
    }

    private static void reportHeap() {
        System.gc();
        long live = CLOSED.stream().filter(ref -> !ref.refersTo(null)).count();
        System.out.printf(Locale.ROOT, "[Vue] closed=%d liveWrappers=%d heapMiB=%.2f%n",
                CLOSED.size(), live, ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed()/1048576.0);
    }

    @Override
    public void removed() {
        try {
            release();
        } finally {
            super.removed();
        }
    }

    private void release() {
        long start = System.nanoTime();
        try {
            if (watcher != null) {
                status("closed");
                watcher.destroy();
                watcher = null;
                if (fixture != null) {
                    try {
                        Files.deleteIfExists(fixture);
                        Files.deleteIfExists(fixture.getParent());
                    } catch (IOException error) {
                        fixture.toFile().deleteOnExit();
                    }
                }
            }
            if (nodes != null) for (OreToggle node : nodes) node.setOnChanged(null);
            if (pairs != null) pairs.unbind();
            if (app != null) app.invokeMember("close");
            if (pairs != null && app != null) pairs.verifyClosed(app);
        } finally {
            app = null;
            form = null;
            hub = null;
            aotInstance = null;
            aotSync = null;
            change = null;
            try {
                if (host != null) host.unmount();
            } finally {
                host = null;
                nodes = null;
                if (context != null) {
                    context.close(true);
                    if (MANUAL || SFC || HUB) {
                        engine.close();
                        engine = null;
                        script = null;
                    } else CLOSED.add(new WeakReference<>(context));
                    context = null;
                }
            }
        }
        System.out.println("[Vue] releaseMs=" + (System.nanoTime()-start)/1e6);
    }

    private static final class Finish extends Screen {
        private Finish() {
            super(Component.empty());
        }

        @Override
        public void tick() {
            if (CLOSED.size() != CYCLES) throw new IllegalStateException("missing close");
            engine.close();
            engine = null;
            script = null;
            reportHeap();
            Minecraft.getInstance().stop();
        }
    }
}
