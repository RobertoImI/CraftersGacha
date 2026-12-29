package org.crafterscr.craftersgacha.service;

import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.phys.Vec3;
import org.crafterscr.craftersgacha.data.GachaDefinition;
import org.crafterscr.craftersgacha.data.Rarity;
import org.joml.Vector3f;

import java.util.List;

/**
 * Efectos al ganar. Cuanto mayor es la rareza, más espectáculo:
 *
 * - común: solo el sonido de siempre;
 * - raro: destello de color y sonido;
 * - épico: además fuegos artificiales y título;
 * - legendario: además tótem, más fuegos y anuncio a los cercanos.
 */
public final class CelebrationService {

    private static final double FIREWORK_RANGE = 64.0D;

    /** Radio del anuncio de legendarios en el chat. */
    private static final double ANNOUNCE_RANGE = 16.0D;

    private CelebrationService() {
    }

    public static ParticleOptions dust(
            Rarity rarity,
            float scale
    ) {
        int rgb = rarity.getRgb();

        return new DustParticleOptions(
                new Vector3f(
                        ((rgb >> 16) & 0xFF) / 255.0F,
                        ((rgb >> 8) & 0xFF) / 255.0F,
                        (rgb & 0xFF) / 255.0F
                ),
                scale
        );
    }

    /** "5x Carne", con el color de la rareza. */
    public static MutableComponent describe(
            GachaDefinition.Reward reward
    ) {
        return Component
                .literal(
                        reward.getAmount()
                                + "x "
                                + reward
                                .getItem()
                                .getHoverName()
                                .getString()
                )
                .withStyle(
                        reward.getRarity() == Rarity.COMUN
                                ? ChatFormatting.YELLOW
                                : reward.getRarity().getColor()
                );
    }

    /**
     * Efectos en el mundo, visibles para todos los cercanos.
     */
    public static void burst(
            ServerLevel level,
            Vec3 center,
            Rarity rarity
    ) {
        if (!rarity.isAtLeast(Rarity.RARO)) {
            return;
        }

        level.sendParticles(
                dust(rarity, 1.4F),
                center.x,
                center.y,
                center.z,
                40,
                0.5D,
                0.5D,
                0.5D,
                0.05D
        );

        level.playSound(
                null,
                center.x,
                center.y,
                center.z,
                rarity == Rarity.LEGENDARIO
                        ? SoundEvents.UI_TOAST_CHALLENGE_COMPLETE
                        : SoundEvents.PLAYER_LEVELUP,
                SoundSource.PLAYERS,
                0.8F,
                1.0F
        );

        if (rarity == Rarity.LEGENDARIO) {
            level.sendParticles(
                    ParticleTypes.TOTEM_OF_UNDYING,
                    center.x,
                    center.y,
                    center.z,
                    80,
                    0.3D,
                    0.5D,
                    0.3D,
                    0.4D
            );
        }

        if (rarity.isAtLeast(Rarity.EPICO)) {
            firework(level, center.add(0.0D, 2.5D, 0.0D), rarity);
        }
    }

    /**
     * Fuego artificial que existe únicamente en los clientes.
     *
     * Uno real haría daño a los jugadores que estén al lado.
     */
    public static void firework(
            ServerLevel level,
            Vec3 pos,
            Rarity rarity
    ) {
        ItemStack stack =
                new ItemStack(Items.FIREWORK_ROCKET);

        stack.set(
                DataComponents.FIREWORKS,
                new Fireworks(
                        1,
                        List.of(
                                new FireworkExplosion(
                                        rarity == Rarity.LEGENDARIO
                                                ? FireworkExplosion.Shape.STAR
                                                : FireworkExplosion.Shape.SMALL_BALL,
                                        IntList.of(rarity.getRgb(), 0xFFFFFF),
                                        IntList.of(rarity.getRgb()),
                                        true,
                                        rarity == Rarity.LEGENDARIO
                                )
                        )
                )
        );

        FireworkRocketEntity rocket =
                new FireworkRocketEntity(
                        level,
                        pos.x,
                        pos.y,
                        pos.z,
                        stack
                );

        List<Packet<?>> packets =
                List.of(
                        spawnPacket(rocket),
                        dataPacket(rocket),
                        // 17 = "explota" en el cliente.
                        new ClientboundEntityEventPacket(rocket, (byte) 17),
                        new ClientboundRemoveEntitiesPacket(rocket.getId())
                );

        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(pos)
                    > FIREWORK_RANGE * FIREWORK_RANGE) {
                continue;
            }

            for (Packet<?> packet : packets) {
                player.connection.send(packet);
            }
        }
    }

    /** Título en pantalla para el ganador. */
    public static void showTitle(
            ServerPlayer player,
            GachaDefinition.Reward reward
    ) {
        Rarity rarity = reward.getRarity();

        if (!rarity.isAtLeast(Rarity.EPICO)) {
            return;
        }

        player.connection.send(
                new ClientboundSetTitlesAnimationPacket(5, 50, 15)
        );

        player.connection.send(
                new ClientboundSetSubtitleTextPacket(describe(reward))
        );

        player.connection.send(
                new ClientboundSetTitleTextPacket(
                        Component
                                .literal(
                                        "¡"
                                                + rarity.getDisplayName().toUpperCase(java.util.Locale.ROOT)
                                                + "!"
                                )
                                .withStyle(
                                        rarity.getColor(),
                                        ChatFormatting.BOLD
                                )
                )
        );
    }

    /**
     * Anuncio en el chat, solo para legendarios y solo
     * para los jugadores que estén cerca del cofre.
     */
    public static void announce(
            ServerLevel level,
            Vec3 center,
            ServerPlayer winner,
            GachaDefinition.Reward reward,
            String gachaId
    ) {
        if (reward.getRarity() != Rarity.LEGENDARIO) {
            return;
        }

        Component message =
                Component
                        .literal("★ ")
                        .withStyle(ChatFormatting.GOLD)
                        .append(
                                Component
                                        .literal(winner.getScoreboardName())
                                        .withStyle(ChatFormatting.YELLOW)
                        )
                        .append(" ganó ")
                        .append(describe(reward))
                        .append(" en el gacha " + gachaId);

        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(center)
                    <= ANNOUNCE_RANGE * ANNOUNCE_RANGE) {
                player.sendSystemMessage(message);
            }
        }
    }

    // =====================================================================
    // Paquetes de entidades que nunca se agregan al mundo
    // =====================================================================

    static Packet<?> spawnPacket(Entity entity) {
        return new ClientboundAddEntityPacket(
                entity.getId(),
                entity.getUUID(),
                entity.getX(),
                entity.getY(),
                entity.getZ(),
                0.0F,
                0.0F,
                entity.getType(),
                0,
                Vec3.ZERO,
                0.0D
        );
    }

    static Packet<?> dataPacket(Entity entity) {
        var values =
                entity.getEntityData().getNonDefaultValues();

        return new ClientboundSetEntityDataPacket(
                entity.getId(),
                values == null ? List.of() : values
        );
    }
}
