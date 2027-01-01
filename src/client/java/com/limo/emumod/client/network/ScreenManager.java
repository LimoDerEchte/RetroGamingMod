package com.limo.emumod.client.network;

import com.limo.emumod.client.bridge.NativeClient;
import com.limo.emumod.util.AudioCodec;
import com.limo.emumod.util.VideoCodec;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import org.joml.Vector2i;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import static com.limo.emumod.client.EmuModClient.mc;

public class ScreenManager {
    private static final Map<Integer, ExternalTextureProvider> displays = new ConcurrentHashMap<>();
    private static final Map<Integer, Vector2i> displaySizes = new ConcurrentHashMap<>();
    private static final Map<Integer, NativeImage> images = new ConcurrentHashMap<>();
    private static final Map<Integer, TextureResources> resources = new ConcurrentHashMap<>();
    private static final List<Integer> updatedThisFrame = new ArrayList<>();

    private static final Map<UUID, Integer> consoleStreamMapping = new ConcurrentHashMap<>();

    public static void init() {
        LevelRenderEvents.START_MAIN.register((_) -> updatedThisFrame.clear());
    }

    public static void registerDisplay(UUID console, int id, int width, int height, VideoCodec videoCodec, AudioCodec audioCodec) {
        consoleStreamMapping.put(console, id);
        unregisterDisplay(id);
        NativeImage image = NativeClient.registerScreen(id, width, height, videoCodec, audioCodec);
        TextureResources res = TextureResources.from2dImage(() -> "emu-dp-" + id, image);
        ExternalTextureProvider provider = new ExternalTextureProvider(res);
        images.put(id, image);
        resources.put(id, res);
        displays.put(id, provider);
        displaySizes.put(id, new Vector2i(width, height));
        mc.getTextureManager().registerProvider(texFromId(id), provider);
    }

    @SuppressWarnings("resource")
    public static void unregisterDisplay(int id) {
        if(!displays.containsKey(id))
            return;
        displays.remove(id);
        NativeClient.unregisterScreen(id);
        NativeImage image = images.remove(id);
        TextureResources res = resources.remove(id);
        RenderSystem.queueFencedTask(() -> {
            mc.getTextureManager().release(texFromId(id));
            res.close();
            image.close();
        });
    }

    public static ExternalTextureProvider retrieveDisplay(UUID uuid) {
        if(!consoleStreamMapping.containsKey(uuid))
            return null;
        return retrieveDisplay(consoleStreamMapping.get(uuid));
    }

    public static ExternalTextureProvider retrieveDisplay(int id) {
        if(!displays.containsKey(id))
            return null;
        if(updatedThisFrame.contains(id))
            return displays.get(id);

        ExternalTextureProvider tex = displays.get(id);
        updatedThisFrame.add(id);
        if(!NativeClient.screenChanged(id))
            return tex;
        images.get(id).writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), resources.get(id).texture());
        return tex;
    }

    public static Vector2i retrieveDisplaySize(UUID uid) {
        if(!consoleStreamMapping.containsKey(uid))
            return null;
        int id = consoleStreamMapping.get(uid);
        if(!displaySizes.containsKey(id))
            return null;
        return displaySizes.get(id);
    }

    public static Identifier texFromId(int id) {
        return Identifier.fromNamespaceAndPath("emumod", "emu-dp-" + id);
    }

    public static Identifier texFromUUID(UUID uuid) {
        if(!consoleStreamMapping.containsKey(uuid))
            return null;
        return texFromId(consoleStreamMapping.get(uuid));
    }
}
