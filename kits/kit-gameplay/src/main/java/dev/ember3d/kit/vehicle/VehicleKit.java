package dev.ember3d.kit.vehicle;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;

/** Registers the components of this package (F3-138), so maps and prefabs can use them. */
@PublicApi
public final class VehicleKit {

    private VehicleKit() {
    }

    public static void register(ComponentRegistry registry) {
        registry.register(Vehicle.class, Vehicle::new);
        registry.register(Wheel.class, Wheel::new);
        registry.register(VehicleControl.class, VehicleControl::new);
        registry.register(PlayerDriver.class, PlayerDriver::new);
        registry.register(Surface.class, Surface::new);
        registry.register(TrackPoint.class, TrackPoint::new);
        registry.register(Racer.class, Racer::new);
        registry.register(Driver.class, Driver::new);
        registry.register(VehicleCamera.class, VehicleCamera::new);
        registry.registerDrawing(TrackPoint.class, new TrackPointDrawing());
    }
}
