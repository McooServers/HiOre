package dev.hiore.components.layout;

import dev.hiore.theme.SizeToken;

/** Token-backed width preset for {@link DialogPage}. */
public enum DialogSize {
    COMPACT(SizeToken.MODAL_W_SM),
    STANDARD(SizeToken.MODAL_W_MD);

    private final SizeToken width;

    DialogSize(SizeToken width) {
        this.width = width;
    }

    public SizeToken width() {
        return width;
    }
}
