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

    public record Spot(Object key, Vec3 pos, boolean relative) {
        private static final Spot SELF = new Spot("self", Vec3.ZERO, true);
    }

    public static void init() {
        ClientBlockEntityEvents.BLOCK_ENTITY_LOAD.register((entity, _) -> {
            if(entity instanceof MonitorBlockEntity || entity instanceof GenericConsoleBlockEntity)
                blocks.add(entity);
        });
        ClientBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((entity, _) -> blocks.remove(entity));
    }

    public static Map<UUID, Set<Spot>> locate(ClientLevel level, LocalPlayer player) {
        Map<UUID, Set<Spot>> spots = new HashMap<>();
        Map<UUID, Set<Spot>> consoles = new HashMap<>();

        blocks.removeIf(entity -> entity.isRemoved() || entity.getLevel() != level);
        for(BlockEntity entity : blocks) {
            Spot spot = new Spot(entity.getBlockPos(), Vec3.atCenterOf(entity.getBlockPos()), false);
            if(entity instanceof MonitorBlockEntity monitor && monitor.consoleId != null)
                put(spots, monitor.consoleId, spot);
            else if(entity instanceof GenericConsoleBlockEntity console && console.consoleId != null)
                put(consoles, console.consoleId.consoleId(), spot);
        }
        consoles.forEach(spots::putIfAbsent);

        for(Entity entity : level.entitiesForRendering()) {
            switch (entity) {
                case LivingEntity living when living != player -> {
                    Spot spot = new Spot(living.getId(), living.getEyePosition(), false);
                    putItem(spots, living.getMainHandItem(), spot);
                    putItem(spots, living.getOffhandItem(), spot);
                }
                case ItemEntity item -> putItem(spots, item.getItem(), new Spot(item.getId(), item.position(), false));
                case ItemFrame frame -> putItem(spots, frame.getItem(), new Spot(frame.getId(), frame.position(), false));
                default -> { }
            }
        }

        Inventory inventory = player.getInventory();
        for(int slot = 0; slot < inventory.getContainerSize(); slot++)
            putItem(spots, inventory.getItem(slot), Spot.SELF);
        putItem(spots, player.containerMenu.getCarried(), Spot.SELF);
        return spots;
    }

    private static void putItem(Map<UUID, Set<Spot>> spots, ItemStack stack, Spot spot) {
        ConsoleComponent console = stack.get(EmuComponents.CONSOLE);
        if(console != null)
            put(spots, console.consoleId(), spot);
    }

    private static void put(Map<UUID, Set<Spot>> spots, UUID console, Spot spot) {
        spots.computeIfAbsent(console, _ -> new HashSet<>()).add(spot);
    }
}
