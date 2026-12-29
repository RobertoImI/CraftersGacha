package org.crafterscr.craftersgacha.service;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.crafterscr.craftersgacha.data.GachaChestLink;
import org.crafterscr.craftersgacha.data.GachaDefinition;
import org.crafterscr.craftersgacha.data.GachaManager;
import org.crafterscr.craftersgacha.data.ParticleShape;
import org.crafterscr.craftersgacha.util.GachaBlockUtil;

/**
 * Genera partículas alrededor de los cofres.
 *
 * La nube se envía cada 10 ticks. Las formas necesitan más
 * frecuencia para verse fluidas: cada 2 ticks, pero pocos puntos.
 */
public final class ParticleService {

    /** Límite de puntos por pulso de una forma. */
    private static final int MAX_SHAPE_POINTS = 12;

    private ParticleService() {
    }

    public static void tick(
            MinecraftServer server
    ) {
        GachaManager manager =
                GachaManager.get(server);

        int tick =
                server.getTickCount();

        for (GachaChestLink link :
                manager.getChestLinks()) {

            GachaDefinition definition =
                    manager.getGacha(
                            link.gachaId()
                    );

            if (definition == null) {
                continue;
            }

            GachaDefinition.ParticleSettings settings =
                    definition.getParticleSettings();

            if (!settings.isEnabled()) {
                continue;
            }

            if (settings.getShape() == ParticleShape.NUBE
                    && tick % 10 != 0) {
                continue;
            }

            ServerLevel level =
                    getLevel(
                            server,
                            link.dimension()
                    );

            if (level == null
                    || !level.hasChunkAt(link.pos())) {
                continue;
            }

            Vec3 center =
                    GachaBlockUtil.getChestCenter(
                            level,
                            link.pos()
                    );

            if (settings.getShape() != ParticleShape.NUBE) {
                // Un double chest necesita un poco más de radio.
                double extra =
                        center.distanceToSqr(
                                Vec3.atBottomCenterOf(link.pos())
                        ) > 0.01D
                                ? 0.5D
                                : 0.0D;

                drawShape(
                        level,
                        center,
                        settings,
                        settings.getRadius() + extra,
                        tick
                );

                continue;
            }

            level.sendParticles(
                    settings.getParticle(),

                    center.x,
                    center.y + 1.0D,
                    center.z,

                    settings.getCount(),

                    settings.getRadius(),
                    0.25D,
                    settings.getRadius(),

                    settings.getSpeed()
            );
        }
    }

    private static void drawShape(
            ServerLevel level,
            Vec3 center,
            GachaDefinition.ParticleSettings settings,
            double radius,
            int tick
    ) {
        int points =
                Math.min(
                        settings.getCount(),
                        MAX_SHAPE_POINTS
                );

        for (int i = 0; i < points; i++) {
            double part = i / (double) points;

            switch (settings.getShape()) {
                case ANILLO -> point(
                        level,
                        center,
                        settings,
                        tick * 0.12D + part * Math.TAU,
                        radius,
                        0.6D + Math.sin(tick * 0.05D) * 0.45D
                );

                case ESPIRAL -> {
                    double rise = (tick * 0.02D + part) % 1.0D;

                    point(
                            level,
                            center,
                            settings,
                            rise * Math.TAU * 2.0D,
                            radius * (1.0D - rise * 0.7D),
                            rise * 1.8D
                    );
                }

                case HELICE -> {
                    double rise = (tick * 0.02D + part) % 1.0D;
                    double angle = rise * Math.TAU * 1.5D;

                    point(level, center, settings, angle, radius, rise * 1.8D);
                    point(level, center, settings, angle + Math.PI, radius, rise * 1.8D);
                }

                case COLUMNA -> {
                    double rise = (tick * 0.04D + part) % 1.0D;

                    point(
                            level,
                            center,
                            settings,
                            0.0D,
                            0.0D,
                            1.0D + rise * 4.0D
                    );
                }

                default -> {
                }
            }
        }
    }

    private static void point(
            ServerLevel level,
            Vec3 center,
            GachaDefinition.ParticleSettings settings,
            double angle,
            double radius,
            double height
    ) {
        level.sendParticles(
                settings.getParticle(),
                center.x + Math.cos(angle) * radius,
                center.y + height,
                center.z + Math.sin(angle) * radius,
                1,
                0.0D,
                0.0D,
                0.0D,
                settings.getSpeed()
        );
    }

    private static ServerLevel getLevel(
            MinecraftServer server,
            String dimension
    ) {
        ResourceLocation location =
                ResourceLocation.tryParse(
                        dimension
                );

        if (location == null) {
            return null;
        }

        return server.getLevel(
                ResourceKey.create(
                        Registries.DIMENSION,
                        location
                )
        );
    }
}