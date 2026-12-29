package org.crafterscr.craftersgacha.data;

import net.minecraft.ChatFormatting;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Rareza de un premio.
 *
 * Es solamente visual: la probabilidad la sigue decidiendo el peso.
 */
public enum Rarity {

    COMUN("Común", ChatFormatting.WHITE, 0xFFFFFF),
    RARO("Raro", ChatFormatting.AQUA, 0x55FFFF),
    EPICO("Épico", ChatFormatting.LIGHT_PURPLE, 0xFF55FF),
    LEGENDARIO("Legendario", ChatFormatting.GOLD, 0xFFAA00);

    private final String displayName;
    private final ChatFormatting color;
    private final int rgb;

    Rarity(String displayName, ChatFormatting color, int rgb) {
        this.displayName = displayName;
        this.color = color;
        this.rgb = rgb;
    }

    /** Nombre que se usa en comandos y en el JSON. */
    public String getId() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String getDisplayName() {
        return displayName;
    }

    public ChatFormatting getColor() {
        return color;
    }

    public int getRgb() {
        return rgb;
    }

    public boolean isAtLeast(Rarity other) {
        return ordinal() >= other.ordinal();
    }

    /** Devuelve null si no existe. */
    public static Rarity byId(String id) {
        for (Rarity rarity : values()) {
            if (rarity.getId().equalsIgnoreCase(id)) {
                return rarity;
            }
        }

        return null;
    }

    public static List<String> ids() {
        return Arrays.stream(values())
                .map(Rarity::getId)
                .toList();
    }
}
