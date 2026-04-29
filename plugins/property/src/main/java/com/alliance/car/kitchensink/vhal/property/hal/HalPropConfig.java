/*
 * Copyright (c) 2023 LG Electronics Inc.
 * SPDX-License-Identifier: LicenseRef-LGE-Proprietary
 */

package com.alliance.car.kitchensink.vhal.property.hal;

public abstract class HalPropConfig {
    public abstract int getPropId();

    public abstract int getAccess();

    public abstract int getChangeMode();

    public abstract HalAreaConfig[] getAreaConfigs();

    public abstract int[] getConfigArray();

    public abstract String getConfigString();

    public abstract float getMinSampleRate();

    public abstract float getMaxSampleRate();
}
