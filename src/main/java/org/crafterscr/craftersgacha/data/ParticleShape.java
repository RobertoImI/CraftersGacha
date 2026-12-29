package org.crafterscr.craftersgacha.data;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Forma en que se dibujan las partículas de un cofre.
 */
public enum ParticleShape {

    /** La nube original sobre el cofre. */
    NUBE,

    /** Un anillo que gira, sube y baja. */
    ANILLO,

    /** Sube girando y se cierra hacia arriba. */
    ESPIRAL,

    /** Dos espirales opuestas. */
    HELICE,

    /** Una columna de luz vertical. */
    COLUMNA;

    public String getId() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Devuelve null si no existe. */
    public static ParticleShape byId(String id) {
        for (ParticleShape shape : values()) {
            if (shape.getId().equalsIgnoreCase(id)) {
                return shape;
            }
        }

        return null;
    }

    public static List<String> ids() {
        return Arrays.stream(values())
                .map(ParticleShape::getId)
                .toList();
    }
}
