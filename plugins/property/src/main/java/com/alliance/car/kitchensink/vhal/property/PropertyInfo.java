/*
 * Copyright (c) 2021 LG Electronics Inc.
 * SPDX-License-Identifier: LicenseRef-LGE-Proprietary
 */

package com.alliance.car.kitchensink.vhal.property;

import java.lang.reflect.Method;

import android.os.SystemProperties;

import com.alliance.car.kitchensink.vhal.property.hal.HalAreaConfig;
import com.alliance.car.kitchensink.vhal.property.hal.HalPropConfig;

class PropertyInfo implements Comparable<PropertyInfo> {

    public final HalPropConfig mConfig;
    public final String mName;
    public final int mPropId;
    public boolean isSubscribe;

    PropertyInfo(HalPropConfig config) {
        mConfig = config;
        mPropId = config.getPropId();
        mName = getPropertyName(mPropId);
        isSubscribe = false;
    }

    @Override
    public String toString() {
        return mName;
    }

    @Override
    public boolean equals(Object other) {
        if (other instanceof PropertyInfo) {
            return ((PropertyInfo) other).mPropId == mPropId;
        }
        return false;
    }

    @Override
    public int hashCode() {
        return mPropId;
    }

    @Override
    public int compareTo(PropertyInfo propertyInfo) {
        return mName.compareTo(propertyInfo.mName);
    }

    public int[] getAreaIds() {
        HalAreaConfig[] areaConfigs = mConfig.getAreaConfigs();
        int[] areaIds = new int[areaConfigs.length];
        for (int i = 0; i < areaIds.length; i++) {
            areaIds[i] = areaConfigs[i].getAreaId();
        }
        return areaIds;
    }

    private String getPropertyName(int propId) {
        String propName = PropertyUtil.getAllianceVehiclePropertyName(propId);

        if (propName.startsWith("0x")) {
            propName = PropertyUtil.getVehiclePropertyName(propId);
        }

        if (propName.startsWith("0x")) {
            propName = TestProperty.toString(propId);
        }
        return propName;
    }
}
