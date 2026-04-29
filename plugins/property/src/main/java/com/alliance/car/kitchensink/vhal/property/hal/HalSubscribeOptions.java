/*
 * Copyright (c) 2023 LG Electronics Inc.
 * SPDX-License-Identifier: LicenseRef-LGE-Proprietary
 */

package com.alliance.car.kitchensink.vhal.property.hal;

public abstract class HalSubscribeOptions {
    public abstract int getPropId();

    public abstract int[] getAreaIds();

    public abstract float getSampleRate();

    public abstract void setPropId(int propId);

    public abstract void setAreaIds(int[] areaIds);

    public abstract void setSampleRate(float sampleRate);

    public abstract Object origin();
}
