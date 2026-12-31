package com.limo.emumod;

import com.limo.emumod.bridge.NativeGenericConsole;
import com.limo.emumod.network.C2S;
import com.limo.emumod.network.S2C;
import com.limo.emumod.network.ServerHandler;
import com.limo.emumod.network.ServerEvents;
import com.limo.emumod.registry.EmuBlockEntities;
import com.limo.emumod.registry.EmuComponents;
import com.limo.emumod.registry.EmuItems;
import com.limo.emumod.util.RequirementManager;
import com.limo.emumod.util.FileUtil;
import net.fabricmc.api.ModInitializer;
import net.minecraft.util.RandomSource;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class EmuMod implements ModInitializer {
    @SuppressWarnings("unused")
    public static final Logger LOGGER_BRIDGE = LogManager.getLogger("EmuModNative");
    public static final Logger LOGGER = LogManager.getLogger(EmuMod.class);

    public static final RandomSource RANDOM = RandomSource.create();
    public static final UUID UUID_ZERO = UUID.fromString("00000000-0000-0000-0000-0000000000");

    public static final Map<UUID, NativeGenericConsole> running = new HashMap<>();

    public static boolean REQUIREMENTS_MET;

    @Override
    public void onInitialize() {
        FileUtil.initGeneric();
        REQUIREMENTS_MET = RequirementManager.init();

        EmuComponents.init();
        EmuItems.init();
        EmuBlockEntities.init();
        S2C.init();
        C2S.init();

        if(!REQUIREMENTS_MET)
            return;
        ServerHandler.init();
        ServerEvents.init();
    }
}
