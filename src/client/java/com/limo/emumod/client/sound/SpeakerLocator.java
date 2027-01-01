package com.limo.emumod.client.sound;

import com.limo.emumod.components.ConsoleComponent;
import com.limo.emumod.console.GenericConsoleBlockEntity;
import com.limo.emumod.monitor.MonitorBlockEntity;
import com.limo.emumod.registry.EmuComponents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientBlockEntityEvents;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.*;

public class SpeakerLocator {
    private static final Set<BlockEntity> blocks = Collections.newSetFromMap(new IdentityHashMap<>());

    public record Spot(Vec3 pos, boolean relative) {
        private static final Spot SELF = new Spot(Vec3.ZERO, true);
    }

    public static void init() {
        ClientBlockEntityEvents.BLOCK_ENTITY_LOAD.register((entity, _) -> {
            if(entity instanceof MonitorBlockEntity || entity instanceof GenericConsoleBlockEntity)
                blocks.add(entity);
        });
        ClientBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((entity, _) -> blocks.remove(entity));
    }

    public static Map<UUID, Spot> locate(ClientLevel level, LocalPlayer player, Vec3 listener) {
        Map<UUID, Spot> monitors = new HashMap<>();
        Map<UUID, Spot> consoles = new HashMap<>();
        Map<UUID, Spot> items = new HashMap<>();

        blocks.removeIf(entity -> entity.isRemoved() || entity.getLevel() != level);
        for(BlockEntity entity : blocks) {
            Vec3 pos = Vec3.atCenterOf(entity.getBlockPos());
            if(entity instanceof MonitorBlockEntity monitor && monitor.consoleId != null)
                putClosest(monitors, monitor.consoleId, pos, listener);
            else if(entity instanceof GenericConsoleBlockEntity console && console.consoleId != null)
                putClosest(consoles, console.consoleId.consoleId(), pos, listener);
        }

        for(Entity entity : level.entitiesForRendering()) {
            switch (entity) {
                case LivingEntity living when living != player -> {
                    putItem(items, living.getMainHandItem(), living.getEyePosition(), listener);
                    putItem(items, living.getOffhandItem(), living.getEyePosition(), listener);
                }
                case ItemEntity item -> putItem(items, item.getItem(), item.position(), listener);
                case ItemFrame frame -> putItem(items, frame.getItem(), frame.position(), listener);
                default -> { }
            }
        }

        Inventory inventory = player.getInventory();
        for(int slot = 0; slot < inventory.getContainerSize(); slot++)
            putSelf(items, inventory.getItem(slot));
        putSelf(items, player.containerMenu.getCarried());

        items.putAll(consoles);
        items.putAll(monitors);
        return items;
    }

    private static void putSelf(Map<UUID, Spot> spots, ItemStack stack) {
        ConsoleComponent console = stack.get(EmuComponents.CONSOLE);
        if(console != null)
            spots.put(console.consoleId(), Spot.SELF);
    }

    private static void putItem(Map<UUID, Spot> spots, ItemStack stack, Vec3 pos, Vec3 listener) {
        ConsoleComponent console = stack.get(EmuComponents.CONSOLE);
        if(console != null)
            putClosest(spots, console.consoleId(), pos, listener);
    }

    private static void putClosest(Map<UUID, Spot> spots, UUID console, Vec3 pos, Vec3 listener) {
        Spot current = spots.get(console);
        if(current == null || pos.distanceToSqr(listener) < current.pos().distanceToSqr(listener))
            spots.put(console, new Spot(pos, false));
    }
}
