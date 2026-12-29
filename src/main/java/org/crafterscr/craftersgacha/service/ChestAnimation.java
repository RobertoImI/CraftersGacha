package org.crafterscr.craftersgacha.service;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.crafterscr.craftersgacha.data.GachaChestLink;
import org.crafterscr.craftersgacha.data.GachaDefinition;
import org.crafterscr.craftersgacha.data.GachaManager;
import org.crafterscr.craftersgacha.data.Rarity;
import org.crafterscr.craftersgacha.util.GachaBlockUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Animación sobre el cofre para todos los jugadores cercanos.
 *
 * Se ven la tapa abierta, los premios girando y, en el centro, el mismo
 * objeto que está pasando por el centro de la ruleta. Quien abrió el
 * Gacha la ve de fondo, detrás de su ruleta. Tenerla abierta o cerrada
 * no cambia nada para los demás.
 *
 * Las entidades NO se agregan al mundo: solo se envían por paquetes.
 * Así nunca quedan restos si el servidor se cae.
 */
public final class ChestAnimation {

    private static final int RING_SIZE = 6;

    private static final double RING_RADIUS = 1.1D;

    private static final double VIEW_DISTANCE = 32.0D;

    /** El texto con el nombre del jugador se ve desde más cerca. */
    private static final double TEXT_DISTANCE = 16.0D;

    /** Tiempo que se muestra el premio ganado. */
    private static final int REVEAL_TICKS = 70;

    /** Seguro por si una tirada nunca llegara a terminar. */
    private static final int MAX_SPIN_TICKS = 600;

    private final ServerLevel level;
    private final GachaChestLink link;
    private final UUID openerId;
    private final String openerName;

    /** Centro del cofre, a la altura de su base. */
    private final Vec3 base;

    private final List<Display.ItemDisplay> ring = new ArrayList<>();
    private final Display.ItemDisplay center;
    private final Display.TextDisplay text;

    private final Set<ServerPlayer> viewers = new HashSet<>();

    /** Los que además están a distancia de ver el texto. */
    private final Set<ServerPlayer> textViewers = new HashSet<>();

    private int age = 0;
    private int revealAge = -1;
    private double angle = 0.0D;
    private double progress = 0.0D;
    private Rarity rarity = Rarity.COMUN;

    ChestAnimation(
            ServerPlayer opener,
            GachaChestLink link,
            GachaDefinition definition,
            ItemStack firstItem,
            Rarity firstRarity
    ) {
        this.level = opener.serverLevel();
        this.link = link;
        this.openerId = opener.getUUID();
        this.openerName = opener.getScoreboardName();
        this.base = GachaBlockUtil.getChestCenter(level, link.pos());

        List<GachaDefinition.Reward> rewards =
                new ArrayList<>(definition.getRewards());

        Collections.shuffle(rewards);

        for (int i = 0; i < RING_SIZE && !rewards.isEmpty(); i++) {
            Display.ItemDisplay display =
                    new Display.ItemDisplay(EntityType.ITEM_DISPLAY, level);

            GachaDefinition.Reward reward =
                    rewards.get(i % rewards.size());

            configureItem(
                    display,
                    reward.getItem(),
                    0.4F,
                    reward.getRarity(),
                    false
            );

            ring.add(display);
        }

        positionRing();

        center = new Display.ItemDisplay(EntityType.ITEM_DISPLAY, level);
        configureItem(center, firstItem, 0.6F, firstRarity, false);
        center.setPos(base.x, base.y + 1.55D, base.z);

        text = new Display.TextDisplay(EntityType.TEXT_DISPLAY, level);
        configureText(
                Component
                        .literal(openerName)
                        .withStyle(ChatFormatting.YELLOW)
                        .append(
                                Component
                                        .literal(" está probando suerte...")
                                        .withStyle(ChatFormatting.GRAY)
                        )
        );
        text.setPos(base.x, base.y + 2.1D, base.z);
    }

    public boolean isRevealing() {
        return revealAge >= 0;
    }

    // =====================================================================
    // Avisos de la ruleta
    // =====================================================================

    /** La ruleta avanzó un puesto. */
    public void onStep(
            ItemStack centerItem,
            Rarity centerRarity,
            double progress,
            float pitch
    ) {
        if (isRevealing()) {
            return;
        }

        this.progress = progress;

        configureItem(center, centerItem, 0.6F, centerRarity, false);
        sendChanges(center);

        playSound(SoundEvents.NOTE_BLOCK_HAT.value(), 0.5F, pitch);
    }

    /** La ruleta se detuvo en el premio. */
    public void onFinish(
            GachaDefinition.Reward reward
    ) {
        if (isRevealing()) {
            return;
        }

        revealAge = 0;
        rarity = reward.getRarity();

        // El anillo desaparece y queda solo el premio.
        for (Display.ItemDisplay display : ring) {
            sendToViewers(
                    new ClientboundRemoveEntitiesPacket(display.getId())
            );
        }

        ring.clear();

        configureItem(center, reward.getItem(), 1.0F, rarity, true);
        sendChanges(center);

        center.setPos(base.x, base.y + 1.75D, base.z);
        sendToViewers(new ClientboundTeleportEntityPacket(center));

        MutableComponent message =
                Component
                        .literal(openerName)
                        .withStyle(ChatFormatting.YELLOW)
                        .append(
                                Component
                                        .literal(" ganó\n")
                                        .withStyle(ChatFormatting.WHITE)
                        )
                        .append(CelebrationService.describe(reward));

        if (rarity != Rarity.COMUN) {
            message.append(
                    Component
                            .literal("\n★ " + rarity.getDisplayName() + " ★")
                            .withStyle(rarity.getColor(), ChatFormatting.BOLD)
            );
        }

        configureText(message);
        sendChanges(text, textViewers);

        text.setPos(base.x, base.y + 2.5D, base.z);
        send(textViewers, new ClientboundTeleportEntityPacket(text));

        playSound(SoundEvents.NOTE_BLOCK_PLING.value(), 1.0F, 1.25F);
    }

    // =====================================================================
    // Ciclo de vida
    // =====================================================================

    /** Devuelve true cuando la animación terminó. */
    boolean tick() {
        age++;

        if (!level.hasChunkAt(link.pos())
                || GachaManager
                .get(level.getServer())
                .getChest(level, link.pos()) == null) {
            return true;
        }

        if (age == 1) {
            playLidSound(
                    isBarrel()
                            ? SoundEvents.BARREL_OPEN
                            : SoundEvents.CHEST_OPEN
            );
        }

        if (age % 5 == 1) {
            updateViewers();
        }

        if (isRevealing()) {
            tickReveal();

            return ++revealAge > REVEAL_TICKS;
        }

        // Empieza rápido y frena junto con la ruleta.
        angle += 0.24D - 0.20D * progress;

        if (age % 2 == 0) {
            positionRing();

            for (Display.ItemDisplay display : ring) {
                sendToViewers(
                        new ClientboundTeleportEntityPacket(display)
                );
            }

            for (ServerPlayer viewer : viewers) {
                level.sendParticles(
                        viewer,
                        net.minecraft.core.particles.ParticleTypes.END_ROD,
                        false,
                        base.x,
                        base.y + 1.0D,
                        base.z,
                        1,
                        0.25D,
                        0.1D,
                        0.25D,
                        0.02D
                );
            }
        }

        return age > MAX_SPIN_TICKS;
    }

    private void tickReveal() {
        // Aro de color alrededor del premio.
        if (revealAge % 2 == 0) {
            for (int i = 0; i < 3; i++) {
                double a =
                        revealAge * 0.2D
                                + i * Math.PI * 2.0D / 3.0D;

                for (ServerPlayer viewer : viewers) {
                    level.sendParticles(
                            viewer,
                            CelebrationService.dust(rarity, 1.0F),
                            false,
                            base.x + Math.cos(a) * 0.8D,
                            base.y + 1.75D,
                            base.z + Math.sin(a) * 0.8D,
                            1,
                            0.0D,
                            0.0D,
                            0.0D,
                            0.0D
                    );
                }
            }
        }

        // Dos fuegos artificiales más para los legendarios.
        if (rarity == Rarity.LEGENDARIO
                && (revealAge == 14 || revealAge == 28)) {

            CelebrationService.firework(
                    level,
                    base.add(
                            revealAge == 14 ? 1.5D : -1.5D,
                            4.0D,
                            0.0D
                    ),
                    rarity
            );
        }
    }

    void end() {
        playLidSound(
                isBarrel()
                        ? SoundEvents.BARREL_CLOSE
                        : SoundEvents.CHEST_CLOSE
        );

        for (ServerPlayer viewer : viewers) {
            hideFrom(viewer);
        }

        viewers.clear();
        textViewers.clear();
    }

    // =====================================================================
    // Espectadores
    // =====================================================================

    private void updateViewers() {
        Set<ServerPlayer> current = new HashSet<>();

        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(base)
                    <= VIEW_DISTANCE * VIEW_DISTANCE) {
                current.add(player);
            }
        }

        for (ServerPlayer player : viewers) {
            if (!current.contains(player)) {
                hideFrom(player);
            }
        }

        for (ServerPlayer player : current) {
            if (!viewers.contains(player)) {
                showTo(player);
            }
        }

        viewers.clear();
        viewers.addAll(current);

        updateTextViewers();
    }

    private void updateTextViewers() {
        // Quien salió del radio grande ya no necesita paquetes.
        textViewers.retainAll(viewers);

        for (ServerPlayer player : viewers) {
            boolean near =
                    player.distanceToSqr(base)
                            <= TEXT_DISTANCE * TEXT_DISTANCE;

            if (near && textViewers.add(player)) {
                player.connection.send(CelebrationService.spawnPacket(text));
                player.connection.send(CelebrationService.dataPacket(text));
            } else if (!near && textViewers.remove(player)) {
                player.connection.send(
                        new ClientboundRemoveEntitiesPacket(text.getId())
                );
            }
        }
    }

    private List<Entity> itemEntities() {
        List<Entity> result = new ArrayList<>(ring);

        result.add(center);

        return result;
    }

    private void showTo(ServerPlayer player) {
        for (Entity entity : itemEntities()) {
            player.connection.send(CelebrationService.spawnPacket(entity));
            player.connection.send(CelebrationService.dataPacket(entity));
        }

        setLid(player, true);
    }

    private void hideFrom(ServerPlayer player) {
        List<Entity> entities = itemEntities();

        entities.add(text);

        player.connection.send(
                new ClientboundRemoveEntitiesPacket(
                        entities
                                .stream()
                                .mapToInt(Entity::getId)
                                .toArray()
                )
        );

        setLid(player, false);
    }

    private boolean isBarrel() {
        return level.getBlockState(link.pos()).getBlock()
                instanceof BarrelBlock;
    }

    /** Abre o cierra la tapa solamente para ese jugador. */
    private void setLid(ServerPlayer player, boolean open) {
        if (!level.hasChunkAt(link.pos())) {
            return;
        }

        BlockState state = level.getBlockState(link.pos());

        if (state.getBlock() instanceof BarrelBlock) {
            player.connection.send(
                    new ClientboundBlockUpdatePacket(
                            link.pos(),
                            open
                                    ? state.setValue(BarrelBlock.OPEN, true)
                                    : state
                    )
            );
        } else if (GachaBlockUtil.isSupported(state)) {
            player.connection.send(
                    new ClientboundBlockEventPacket(
                            link.pos(),
                            state.getBlock(),
                            1,
                            open ? 1 : 0
                    )
            );
        }
    }

    private void sendToViewers(Packet<?> packet) {
        send(viewers, packet);
    }

    private static void send(
            Set<ServerPlayer> players,
            Packet<?> packet
    ) {
        for (ServerPlayer player : players) {
            player.connection.send(packet);
        }
    }

    private void sendChanges(Entity entity) {
        sendChanges(entity, viewers);
    }

    private static void sendChanges(
            Entity entity,
            Set<ServerPlayer> players
    ) {
        var changes = entity.getEntityData().packDirty();

        if (changes != null) {
            send(
                    players,
                    new ClientboundSetEntityDataPacket(
                            entity.getId(),
                            changes
                    )
            );
        }
    }

    /** La tapa la oyen todos, también quien abrió el cofre. */
    private void playLidSound(
            net.minecraft.sounds.SoundEvent sound
    ) {
        level.playSound(
                null,
                base.x,
                base.y + 0.5D,
                base.z,
                sound,
                SoundSource.BLOCKS,
                0.6F,
                1.0F
        );
    }

    /** Lo oyen los cercanos; quien mira la ruleta ya tiene sus sonidos. */
    private void playSound(
            net.minecraft.sounds.SoundEvent sound,
            float volume,
            float pitch
    ) {
        ServerPlayer opener =
                level.getServer()
                        .getPlayerList()
                        .getPlayer(openerId);

        level.playSound(
                opener,
                base.x,
                base.y + 1.0D,
                base.z,
                sound,
                SoundSource.PLAYERS,
                volume,
                pitch
        );
    }

    // =====================================================================
    // Entidades
    // =====================================================================

    private void positionRing() {
        for (int i = 0; i < ring.size(); i++) {
            double a =
                    angle + i * Math.PI * 2.0D / ring.size();

            ring.get(i).setPos(
                    base.x + Math.cos(a) * RING_RADIUS,
                    base.y + 1.45D + Math.sin(a * 2.0D) * 0.12D,
                    base.z + Math.sin(a) * RING_RADIUS
            );
        }
    }

    /**
     * Los setters de Display son privados en 1.21.1,
     * así que cargamos sus propiedades mediante NBT.
     */
    private void configureItem(
            Display.ItemDisplay display,
            ItemStack stack,
            float scale,
            Rarity itemRarity,
            boolean grow
    ) {
        CompoundTag tag = baseTag(scale);

        if (!stack.isEmpty()) {
            tag.put(
                    "item",
                    stack.copyWithCount(1).save(level.registryAccess())
            );
        }

        tag.putString("item_display", "gui");

        // Contorno brillante del color de su rareza.
        tag.putBoolean("Glowing", itemRarity != Rarity.COMUN);
        tag.putInt("glow_color_override", itemRarity.getRgb());

        if (grow) {
            tag.putInt("start_interpolation", 0);
            tag.putInt("interpolation_duration", 8);
        }

        loadKeepingPosition(display, tag);
    }

    private void configureText(Component component) {
        CompoundTag tag = baseTag(1.0F);

        tag.putString(
                "text",
                Component.Serializer.toJson(
                        component,
                        level.registryAccess()
                )
        );
        tag.putString("alignment", "center");
        tag.putBoolean("shadow", true);
        tag.putInt("background", 0);
        tag.putInt("line_width", 300);

        loadKeepingPosition(text, tag);
    }

    private static CompoundTag baseTag(float scale) {
        CompoundTag tag = new CompoundTag();

        tag.putString("billboard", "center");
        tag.putInt("teleport_duration", 2);

        CompoundTag brightness = new CompoundTag();
        brightness.putInt("sky", 15);
        brightness.putInt("block", 15);
        tag.put("brightness", brightness);

        CompoundTag transformation = new CompoundTag();
        transformation.put("translation", floats(0.0F, 0.0F, 0.0F));
        transformation.put("scale", floats(scale, scale, scale));
        transformation.put("left_rotation", floats(0.0F, 0.0F, 0.0F, 1.0F));
        transformation.put("right_rotation", floats(0.0F, 0.0F, 0.0F, 1.0F));
        tag.put("transformation", transformation);

        return tag;
    }

    private static ListTag floats(float... values) {
        ListTag list = new ListTag();

        for (float value : values) {
            list.add(FloatTag.valueOf(value));
        }

        return list;
    }

    /** Entity.load() también reinicia la posición. */
    private static void loadKeepingPosition(
            Display display,
            CompoundTag tag
    ) {
        Vec3 position = display.position();

        display.load(tag);
        display.setPos(position.x, position.y, position.z);
    }
}
