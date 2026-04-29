/*
 * Copyright (c) 2023 LG Electronics Inc.
 * SPDX-License-Identifier: LicenseRef-LGE-Proprietary
 */

package com.alliance.car.kitchensink.vhal.property.hal;

public interface HalClientCallback {
    void onPropertyEvent(HalPropValue[] values);

    void onPropertySetError(HalPropError[] errors);
}
