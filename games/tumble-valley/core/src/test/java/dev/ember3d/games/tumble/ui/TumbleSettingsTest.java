package dev.ember3d.games.tumble.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ember3d.kit.physics.AimMode;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.save.SaveData;
import org.junit.jupiter.api.Test;

/** F3-093: the game's settings start from the device, change in steps and come back as they were written. */
class TumbleSettingsTest {

    @Test
    void anEmptyStoreGivesTheDevicesDefaults() {
        TumbleSettings desktop = TumbleSettings.read(new SaveData(), GraphicsLevel.HIGH, false);
        assertEquals(GraphicsLevel.HIGH, desktop.graphics);
        assertEquals(100, desktop.resolution);
        assertEquals(AimMode.UNDER_POINTER_AND_SNAP, desktop.aim);
        assertTrue(desktop.landingMarker);
        TumbleSettings phone = TumbleSettings.read(new SaveData(), GraphicsLevel.MEDIUM, true);
        assertEquals(GraphicsLevel.MEDIUM, phone.graphics);
        assertEquals(75, phone.resolution);
    }

    @Test
    void changedSettingsReadBack() {
        SaveData store = new SaveData();
        TumbleSettings s = TumbleSettings.read(store, GraphicsLevel.HIGH, false);
        s.nextGraphics();
        s.nextResolution();
        s.nextAim();
        s.landingMarker = false;
        s.write(store);
        TumbleSettings back = TumbleSettings.read(SaveData.parse(store.toJson()), GraphicsLevel.HIGH, false);
        assertEquals(s.graphics, back.graphics);
        assertEquals(s.resolution, back.resolution);
        assertEquals(s.aim, back.aim);
        assertFalse(back.landingMarker);
    }

    @Test
    void everyValueCyclesBackToTheFirst() {
        TumbleSettings s = TumbleSettings.read(new SaveData(), GraphicsLevel.LOW, false);
        GraphicsLevel g = s.graphics;
        int r = s.resolution;
        AimMode a = s.aim;
        for (int i = 0; i < GraphicsLevel.values().length; i++) {
            s.nextGraphics();
        }
        for (int i = 0; i < 3; i++) {
            s.nextResolution();
        }
        for (int i = 0; i < AimMode.values().length; i++) {
            s.nextAim();
        }
        assertEquals(g, s.graphics);
        assertEquals(r, s.resolution);
        assertEquals(a, s.aim);
    }

    @Test
    void outOfRangeValuesFallBackToTheDefaults() {
        SaveData store = new SaveData();
        store.set(TumbleSettings.GRAPHICS, 99);
        store.set(TumbleSettings.RESOLUTION, 33);
        store.set(TumbleSettings.AIM, -4);
        TumbleSettings s = TumbleSettings.read(store, GraphicsLevel.MEDIUM, false);
        assertEquals(GraphicsLevel.MEDIUM, s.graphics);
        assertEquals(100, s.resolution);
        assertEquals(AimMode.UNDER_POINTER_AND_SNAP, s.aim);
    }
}
