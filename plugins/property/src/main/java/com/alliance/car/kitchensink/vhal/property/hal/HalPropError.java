/*
 * Copyright (c) 2023 LG Electronics Inc.
 * SPDX-License-Identifier: LicenseRef-LGE-Proprietary
 */

package com.alliance.car.kitchensink.vhal.property.hal;

public abstract class HalPropError {
    public abstract int getAreaId();

    public abstract int getPropId();

    public abstract int getErrorCode();
}
