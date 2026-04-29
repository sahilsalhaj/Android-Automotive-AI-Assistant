/*
 * Copyright (c) 2023 LG Electronics Inc.
 * SPDX-License-Identifier: LicenseRef-LGE-Proprietary
 */

package com.alliance.car.kitchensink.vhal.property.hal;

public abstract class HalAreaConfig {
    public abstract int getAreaId();

    public abstract int getMinInt32Value();

    public abstract int getMaxInt32Value();

    public abstract long getMinInt64Value();

    public abstract long getMaxInt64Value();

    public abstract float getMinFloatValue();

    public abstract float getMaxFloatValue();
}
