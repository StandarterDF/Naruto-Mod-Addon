package com.sekwah.narutoaddon.util;

import net.minecraft.resources.ResourceLocation;

/**
 * Texture and geometry of the chakra/stamina bars.
 *
 * <p>Only the texture id and two numbers, no client classes, so the config can read the enum on
 * a dedicated server while the HUD uses the same values on the client.</p>
 */
public class BarDesigns {
    private static final ResourceLocation DEFAULTTEXTURE = new ResourceLocation("narutomod", "textures/gui/chakrabars/defaultbar.png");
    private static final ResourceLocation KATANATEXTURE = new ResourceLocation("narutomod", "textures/gui/chakrabars/katana.png");
    private static final ResourceLocation KUBITEXTURE = new ResourceLocation("narutomod", "textures/gui/chakrabars/kubi.png");
    private static final ResourceLocation KUNAITEXTURE = new ResourceLocation("narutomod", "textures/gui/chakrabars/kunai.png");
    private static final ResourceLocation LAMPSHADETEXTURE = new ResourceLocation("narutomod", "textures/gui/chakrabars/lampshade.png");
    private static final ResourceLocation SCEPTERTEXTURE = new ResourceLocation("narutomod", "textures/gui/chakrabars/scepter.png");
    private static final ResourceLocation SCROLLTEXTURE = new ResourceLocation("narutomod", "textures/gui/chakrabars/scroll.png");
    private static final ResourceLocation UNNAMEDTEXTURE = new ResourceLocation("narutomod", "textures/gui/chakrabars/unnamedbar.png");

    public enum BarInfo {

        DEFAULT(DEFAULTTEXTURE, 86,8),

        KATANA(KATANATEXTURE, 94,1),

        KUBI(KUBITEXTURE, 86,11),

        KUNAI(KUNAITEXTURE, 86,9),

        LAMP(LAMPSHADETEXTURE, 86,8),

        SCEPTER(SCEPTERTEXTURE, 86,9),

        SCROLL(SCROLLTEXTURE, 86,8),

        UNNAMED(UNNAMEDTEXTURE, 74,23),
        ;

        public final ResourceLocation texture;
        public final int width;
        public final int offset;

        BarInfo(ResourceLocation texture, int width, int offset) {

            this.texture = texture;
            this.width = width;
            this.offset = offset;
        }
    }
}
