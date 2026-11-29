package com.trusty;

import com.forevercraft.fixes.ClientWind;

/** The pack's wind at the player (forevercraft_fixes, optional): x and z in blocks a tick, or null where none is known
 *  (other dimensions). Only reached when that mod is loaded (ElytraFlight.WIND); client thread. */
final class ElytraWind {
    private ElytraWind() {
    }

    static double[] perTick() {
        return ClientWind.known() ? new double[] {ClientWind.x() * ClientWind.PER_TICK, ClientWind.z() * ClientWind.PER_TICK} : null;
    }
}
