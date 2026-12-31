package com.limo.emumod.client.screen;

import com.limo.emumod.client.util.ControlHandler;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.NonNull;

import java.util.Map;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

public class RawControllerScreen extends Screen {

    private static final Map<Integer, Short> inputMap = Map.of(
            InputConstants.KEY_I, (short) 0b1, // B
            InputConstants.KEY_RSHIFT, (short) 0b100, // Select
            InputConstants.KEY_RETURN, (short) 0b1000, // Start
            InputConstants.KEY_W, (short) 0b10000, // Up
            InputConstants.KEY_S, (short) 0b100000, // Down
            InputConstants.KEY_A, (short) 0b1000000, // Left
            InputConstants.KEY_D, (short) 0b10000000, // Right
            InputConstants.KEY_J, (short) 0b100000000, // A
            InputConstants.KEY_U, (short) 0b10000000000, // L
            InputConstants.KEY_O, (short) 0b100000000000 // R
    );
    private final ControlHandler controlHandler;

    public RawControllerScreen(int streamId, short port) {
        super(Component.empty());
        controlHandler = new ControlHandler(inputMap, streamId, port);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if(controlHandler.down(input.input()))
            return true;
        return super.keyPressed(input);
    }

    @Override
    public boolean keyReleased(KeyEvent input) {
        if(controlHandler.up(input.input()))
            return true;
        return super.keyReleased(input);
    }

    @Override
    public void extractBackground(@NonNull GuiGraphicsExtractor graphics) {
        // No Background
    }
}
