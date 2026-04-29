/*
 * Copyright (c) 2021 LG Electronics Inc.
 * SPDX-License-Identifier: LicenseRef-LGE-Proprietary
 */

package com.alliance.car.kitchensink.vhal.property;

import java.lang.reflect.Field;

import android.hardware.automotive.vehicle.StatusCode;
import android.hardware.automotive.vehicle.VehicleArea;
import android.hardware.automotive.vehicle.VehiclePropertyAccess;
import android.hardware.automotive.vehicle.VehiclePropertyGroup;
import android.hardware.automotive.vehicle.VehiclePropertyType;
import android.hardware.automotive.vehicle.VehicleProperty;
import android.hardware.automotive.vehicle.VehiclePropertyStatus;
import vendor.alliance.hardware.automotive.vehicle.property.AllianceVehicleProperty;

public class PropertyUtil {

    public PropertyUtil() {
    }

    public static final String getAllianceVehiclePropertyName(int propId) {
        try {
            Field[]fields = AllianceVehicleProperty.class.getDeclaredFields();
            for (Field field : fields) {
                if (field.getType() == int.class && field.getInt(null) == propId) {
                    return field.getName();
                }
            }
        } catch (IllegalAccessException e) {
            e.printStackTrace();
        }
        return "0x" + Integer.toHexString(propId);
    }

    public static final String getVehiclePropertyName(int propId) {
        try {
            Field[]fields = VehicleProperty.class.getDeclaredFields();
            for (Field field : fields) {
                if (field.getType() == int.class && field.getInt(null) == propId) {
                    return field.getName();
                }
            }
        } catch (IllegalAccessException e) {
            e.printStackTrace();
        }
        return "0x" + Integer.toHexString(propId);
    }

    public static final String getVehiclePropertyStatus(int status) {
        try {
            Field[]fields = VehiclePropertyStatus.class.getDeclaredFields();
            for (Field field : fields) {
                if (field.getType() == int.class && field.getInt(null) == status) {
                    return field.getName();
                }
            }
        } catch (IllegalAccessException e) {
            e.printStackTrace();
        }
        return null;
    }

    public static final String getVehiclePropertyType(int type) {
        try {
            Field[]fields = VehiclePropertyType.class.getDeclaredFields();
            for (Field field : fields) {
                if (field.getType() == int.class && field.getInt(null) == type) {
                    return field.getName();
                }
            }
        } catch (IllegalAccessException e) {
            e.printStackTrace();
        }
        return null;
    }

    public static final String getVehiclePropertyGroup(int group) {
        try {
            Field[]fields = VehiclePropertyGroup.class.getDeclaredFields();
            for (Field field : fields) {
                if (field.getType() == int.class && field.getInt(null) == group) {
                    return field.getName();
                }
            }
        } catch (IllegalAccessException e) {
            e.printStackTrace();
        }
        return null;
    }

    public static final String getVehiclePropertyAccess(int access) {
        try {
            Field[]fields = VehiclePropertyAccess.class.getDeclaredFields();
            for (Field field : fields) {
                if (field.getType() == int.class && field.getInt(null) == access) {
                    return field.getName();
                }
            }
        } catch (IllegalAccessException e) {
            e.printStackTrace();
        }
        return null;
    }

    public static final String getVehicleArea(int area) {
        try {
            Field[]fields = VehicleArea.class.getDeclaredFields();
            for (Field field : fields) {
                if (field.getType() == int.class && field.getInt(null) == area) {
                    return field.getName();
                }
            }
        } catch (IllegalAccessException e) {
            e.printStackTrace();
        }
        return null;
    }

    public static final String getStatusCode(int statusCode) {
        try {
            Field[]fields = StatusCode.class.getDeclaredFields();
            for (Field field : fields) {
                if (field.getType() == int.class && field.getInt(null) == statusCode) {
                    return field.getName();
                }
            }
        } catch (IllegalAccessException e) {
            e.printStackTrace();
        }
        return null;
    }
}
