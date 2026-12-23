package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;

/**
 * Whether a building can stand somewhere (F3-148).
 *
 * @param refusal the first reason against it; {@link Refusal#NONE} if there is none
 * @param missing the building or resource that is missing; empty for other reasons
 * @param width cells along X, as turned
 * @param cells what speaks against each cell, row by row along X
 */
@PublicApi
public record BuildCheck(Refusal refusal, String missing, int width, Refusal[] cells) {

    public boolean ok() {
        return refusal == Refusal.NONE;
    }
}
