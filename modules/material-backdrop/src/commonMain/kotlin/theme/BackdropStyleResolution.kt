package top.ltfan.m3x.material.backdrop.theme

import top.ltfan.m3x.backdrop.BackdropStyle

/** Resolves role overrides against receiving defaults while retaining delayed producers. */
internal fun BackdropStyle.resolveAgainst(parent: BackdropStyle): BackdropStyle =
    BackdropStyle.Default {
        colorControls = this@resolveAgainst.colorControls ?: parent.colorControls ?: colorControls
        blur = this@resolveAgainst.blur ?: parent.blur ?: blur
        vibrancy = this@resolveAgainst.vibrancy ?: parent.vibrancy ?: vibrancy
        lens = this@resolveAgainst.lens ?: parent.lens ?: lens
        blurFill = this@resolveAgainst.blurFill ?: parent.blurFill ?: blurFill
        edgeBleed = this@resolveAgainst.edgeBleed ?: parent.edgeBleed ?: edgeBleed
        face = this@resolveAgainst.face ?: parent.face ?: face
        appearanceDark =
            this@resolveAgainst.appearanceDark ?: parent.appearanceDark ?: appearanceDark
        darkOptics = this@resolveAgainst.darkOptics ?: parent.darkOptics ?: darkOptics
        fill = this@resolveAgainst.fill ?: parent.fill ?: fill
        highlight = this@resolveAgainst.highlight ?: parent.highlight ?: highlight
        shadow = this@resolveAgainst.shadow ?: parent.shadow ?: shadow
        innerShadow = this@resolveAgainst.innerShadow ?: parent.innerShadow ?: innerShadow
        interactionLighting =
            this@resolveAgainst.interactionLighting
                ?: parent.interactionLighting
                ?: interactionLighting
        insets = this@resolveAgainst.insets ?: parent.insets ?: insets
    }
