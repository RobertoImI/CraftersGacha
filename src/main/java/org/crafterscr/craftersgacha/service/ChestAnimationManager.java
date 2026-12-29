package org.crafterscr.craftersgacha.service;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.crafterscr.craftersgacha.data.GachaChestLink;
import org.crafterscr.craftersgacha.data.GachaDefinition;
import org.crafterscr.craftersgacha.data.GachaManager;
import org.crafterscr.craftersgacha.data.Rarity;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Animaciones activas. Como máximo hay una por cofre.
 */
public final class ChestAnimationManager {

    private record Active(
            GachaChestLink link,
            ChestAnimation animation
    ) {
    }

    private static final Map<String, Active> ACTIVE =
            new HashMap<>();

    private ChestAnimationManager() {
    }

    /**
     * Devuelve null si otro jugador ya está girando en ese cofre.
     * En ese caso su tirada funciona igual, solo sin animación propia.
     */
    public static ChestAnimation start(
            ServerPlayer opener,
            GachaChestLink link,
            GachaDefinition definition,
            ItemStack firstItem,
            Rarity firstRarity
    ) {
        Active previous = ACTIVE.get(key(link));

        if (previous != null) {
            if (!previous.animation().isRevealing()) {
                return null;
            }

            // Solo estaba mostrando el premio anterior: lo reemplazamos.
            previous.animation().end();
            ACTIVE.remove(key(link));
        }

        ChestAnimation animation =
                new ChestAnimation(
                        opener,
                        link,
                        definition,
                        firstItem,
                        firstRarity
                );

        ACTIVE.put(
                key(link),
                new Active(link, animation)
        );

        // El holograma se aparta mientras dura la animación.
        HologramService.remove(
                opener.serverLevel().getServer(),
                link
        );

        return animation;
    }

    public static boolean isActive(GachaChestLink link) {
        return ACTIVE.containsKey(key(link));
    }

    public static void tick(MinecraftServer server) {
        Iterator<Active> iterator =
                ACTIVE.values().iterator();

        while (iterator.hasNext()) {
            Active active = iterator.next();

            if (!active.animation().tick()) {
                continue;
            }

            active.animation().end();
            iterator.remove();

            // Solo vuelve el holograma si el cofre sigue siendo un Gacha.
            if (GachaManager
                    .get(server)
                    .getChestLinks()
                    .contains(active.link())) {

                HologramService.refresh(server, active.link());
            }
        }
    }

    /** Al cerrar el servidor. Los hologramas se recrean al iniciar. */
    public static void clear() {
        ACTIVE.values().forEach(active -> active.animation().end());
        ACTIVE.clear();
    }

    private static String key(GachaChestLink link) {
        return link.dimension() + "|" + link.pos().asLong();
    }
}
