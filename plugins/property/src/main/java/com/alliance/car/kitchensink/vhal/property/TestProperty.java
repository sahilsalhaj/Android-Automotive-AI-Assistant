/*
 * Copyright (c) 2021 LG Electronics Inc.
 * SPDX-License-Identifier: LicenseRef-LGE-Proprietary
 */

package com.alliance.car.kitchensink.vhal.property;

import android.hardware.automotive.vehicle.VehicleArea;
import android.hardware.automotive.vehicle.VehiclePropertyGroup;
import android.hardware.automotive.vehicle.VehiclePropertyType;

public class TestProperty {
    public static final int VENDOR_EXTENSION_BOOLEAN_PROPERTY =
            (int) (0x101 | VehiclePropertyGroup.VENDOR | VehiclePropertyType.BOOLEAN | VehicleArea.DOOR);
    public static final int VENDOR_EXTENSION_FLOAT_PROPERTY =
            (int) (0x102 | VehiclePropertyGroup.VENDOR | VehiclePropertyType.FLOAT | VehicleArea.SEAT);
    public static final int VENDOR_EXTENSION_INT_PROPERTY =
            (int) (0x103 | VehiclePropertyGroup.VENDOR | VehiclePropertyType.INT32 | VehicleArea.WINDOW);
    public static final int VENDOR_EXTENSION_STRING_PROPERTY =
            (int) (0x104 | VehiclePropertyGroup.VENDOR | VehiclePropertyType.STRING | VehicleArea.GLOBAL);
    public static final int kGenerateFakeDataControllingProperty =
            (int) (0x0666 | VehiclePropertyGroup.VENDOR | VehicleArea.GLOBAL | VehiclePropertyType.MIXED);
    public static final int kSuspendResumeTestProperty =
            (int) (0xFFFF | VehiclePropertyGroup.VENDOR | VehicleArea.GLOBAL | VehiclePropertyType.INT32);


    public TestProperty() {
    }

    public static final String toString(int o) {
        if (o == VENDOR_EXTENSION_BOOLEAN_PROPERTY) {
            return "VENDOR_EXTENSION_BOOLEAN_PROPERTY(Test Property)";
        } else if (o == VENDOR_EXTENSION_FLOAT_PROPERTY) {
            return "VENDOR_EXTENSION_FLOAT_PROPERTY(Test Property)";
        } else if (o == VENDOR_EXTENSION_INT_PROPERTY) {
            return "VENDOR_EXTENSION_INT_PROPERTY(Test Property)";
        } else if (o == VENDOR_EXTENSION_STRING_PROPERTY) {
            return "VENDOR_EXTENSION_STRING_PROPERTY(Test Property)";
        } else if (o == kGenerateFakeDataControllingProperty) {
            return "kGenerateFakeDataControllingProperty(Test Property)";
        } else if (o == kSuspendResumeTestProperty) {
            return "kSuspendResumeTestProperty(Test Property)";
        } else {
            return "0x" + Integer.toHexString(o);
        }
    }
}
