/*
 * Copyright (c) 2023 LG Electronics Inc.
 * SPDX-License-Identifier: LicenseRef-LGE-Proprietary
 */

package com.alliance.car.kitchensink.vhal.property.hal;

public abstract class HalPropValue {
    public abstract long getTimestamp();

    public abstract int getAreaId();

    public abstract int getPropId();

    public abstract int getStatus();

    public abstract int[] getInt32Values();

    public abstract float[] getFloatValues();

    public abstract long[] getInt64Values();

    public abstract byte[] getByteValues();

    public abstract String getStringValue();

    public abstract void setTimestamp(long timestamp);

    public abstract void setAreaId(int areaId);

    public abstract void setPropId(int propId);

    public abstract void setStatus(int status);

    public abstract void setInt32Values(int[] values);

    public abstract void setFloatValues(float[] values);

    public abstract void setInt64Values(long[] values);

    public abstract void setByteValues(byte[] values);

    public abstract void setStringValue(String value);

    public abstract Object origin();
}
