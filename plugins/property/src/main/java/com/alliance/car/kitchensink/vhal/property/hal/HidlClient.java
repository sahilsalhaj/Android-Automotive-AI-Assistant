/*
 * Copyright (c) 2023 LG Electronics Inc.
 * SPDX-License-Identifier: LicenseRef-LGE-Proprietary
 */

package com.alliance.car.kitchensink.vhal.property.hal;

import android.hardware.automotive.vehicle.V2_0.IVehicle;
import android.hardware.automotive.vehicle.V2_0.IVehicleCallback;
import android.hardware.automotive.vehicle.V2_0.StatusCode;
import android.hardware.automotive.vehicle.V2_0.SubscribeFlags;
import android.hardware.automotive.vehicle.V2_0.SubscribeOptions;
import android.hardware.automotive.vehicle.V2_0.VehicleAreaConfig;
import android.hardware.automotive.vehicle.V2_0.VehiclePropConfig;
import android.hardware.automotive.vehicle.V2_0.VehiclePropValue;
import android.os.RemoteException;
import android.os.SystemProperties;
import android.util.Log;

import java.util.ArrayList;
import java.util.NoSuchElementException;

final class HidlClient extends HalClient {
    private static final String TAG = HidlClient.class.getSimpleName();

    private IVehicle mVehicle;

    HidlClient() {
        String instanceName = SystemProperties.get("ro.vehicle.hal", "default");
        try {
            mVehicle = IVehicle.getService(instanceName);
        } catch (RemoteException e) {
            Log.e(TAG, "Failed to get IVehicle/" + instanceName + " service", e);
        } catch (NoSuchElementException e) {
            Log.e(TAG, "IVehicle/" + instanceName + " service not registered yet");
        }
    }

    private static final class HidlAreaConfig extends HalAreaConfig {
        private final VehicleAreaConfig mConfig;

        HidlAreaConfig(VehicleAreaConfig config) {
            mConfig = config;
        }

        @Override
        public int getAreaId() {
            return mConfig.areaId;
        }

        @Override
        public int getMinInt32Value() {
            return mConfig.minInt32Value;
        }

        @Override
        public int getMaxInt32Value() {
            return mConfig.maxInt32Value;
        }

        @Override
        public long getMinInt64Value() {
            return mConfig.minInt64Value;
        }

        @Override
        public long getMaxInt64Value() {
            return mConfig.maxInt64Value;
        }

        @Override
        public float getMinFloatValue() {
            return mConfig.minFloatValue;
        }

        @Override
        public float getMaxFloatValue() {
            return mConfig.maxFloatValue;
        }
    }

    private static final class HidlPropConfig extends HalPropConfig {
        private final VehiclePropConfig mConfig;

        HidlPropConfig(VehiclePropConfig config) {
            mConfig = config;
        }

        @Override
        public int getPropId() {
            return mConfig.prop;
        }

        @Override
        public int getAccess() {
            return mConfig.access;
        }

        @Override
        public int getChangeMode() {
            return mConfig.changeMode;
        }

        @Override
        public HalAreaConfig[] getAreaConfigs() {
            int size = mConfig.areaConfigs.size();
            HalAreaConfig[] areaConfigs = new HalAreaConfig[size];
            for (int i = 0; i < size; i++) {
                areaConfigs[i] = new HidlAreaConfig(mConfig.areaConfigs.get(i));
            }
            return areaConfigs;
        }

        @Override
        public int[] getConfigArray() {
            return HalUtils.toIntArray(mConfig.configArray);
        }

        @Override
        public String getConfigString() {
            return mConfig.configString;
        }

        @Override
        public float getMinSampleRate() {
            return mConfig.minSampleRate;
        }

        @Override
        public float getMaxSampleRate() {
            return mConfig.maxSampleRate;
        }
    }

    private static final class HidlPropValue extends HalPropValue {
        private final VehiclePropValue mValue;

        HidlPropValue(VehiclePropValue value) {
            mValue = value;
        }

        HidlPropValue() {
            this(new VehiclePropValue());
        }

        @Override
        public long getTimestamp() {
            return mValue.timestamp;
        }

        @Override
        public int getAreaId() {
            return mValue.areaId;
        }

        @Override
        public int getPropId() {
            return mValue.prop;
        }

        @Override
        public int getStatus() {
            return mValue.status;
        }

        @Override
        public int[] getInt32Values() {
            return HalUtils.toIntArray(mValue.value.int32Values);
        }

        @Override
        public float[] getFloatValues() {
            return HalUtils.toFloatArray(mValue.value.floatValues);
        }

        @Override
        public long[] getInt64Values() {
            return HalUtils.toLongArray(mValue.value.int64Values);
        }

        @Override
        public byte[] getByteValues() {
            return HalUtils.toByteArray(mValue.value.bytes);
        }

        @Override
        public String getStringValue() {
            return mValue.value.stringValue;
        }

        @Override
        public void setTimestamp(long timestamp) {
            mValue.timestamp = timestamp;
        }

        @Override
        public void setAreaId(int areaId) {
            mValue.areaId = areaId;
        }

        @Override
        public void setPropId(int propId) {
            mValue.prop = propId;
        }

        @Override
        public void setStatus(int status) {
            mValue.status = status;
        }

        @Override
        public void setInt32Values(int[] values) {
            mValue.value.int32Values = HalUtils.toIntList(values);
        }

        @Override
        public void setFloatValues(float[] values) {
            mValue.value.floatValues = HalUtils.toFloatList(values);
        }

        @Override
        public void setInt64Values(long[] values) {
            mValue.value.int64Values = HalUtils.toLongList(values);
        }

        @Override
        public void setByteValues(byte[] values) {
            mValue.value.bytes = HalUtils.toByteList(values);
        }

        @Override
        public void setStringValue(String value) {
            mValue.value.stringValue = value;
        }

        @Override
        public Object origin() {
            return mValue;
        }
    }

    private static final class HidlPropError extends HalPropError {
        private final int mAreaId;
        private final int mPropId;
        private final int mErrorCode;

        HidlPropError(int errorCode, int propId, int areaId) {
            mAreaId = areaId;
            mPropId = propId;
            mErrorCode = errorCode;
        }

        @Override
        public int getAreaId() {
            return mAreaId;
        }

        @Override
        public int getPropId() {
            return mPropId;
        }

        @Override
        public int getErrorCode() {
            return mErrorCode;
        }
    }

    private static final class HidlSubscribeOptions extends HalSubscribeOptions {
        private final SubscribeOptions mOptions;

        HidlSubscribeOptions(SubscribeOptions options) {
            mOptions = options;
        }

        HidlSubscribeOptions() {
            this(new SubscribeOptions());
        }

        @Override
        public int getPropId() {
            return mOptions.propId;
        }

        @Override
        public int[] getAreaIds() {
            return new int[0];
        }

        @Override
        public float getSampleRate() {
            return mOptions.sampleRate;
        }

        @Override
        public void setPropId(int propId) {
            mOptions.propId = propId;
        }

        @Override
        public void setAreaIds(int[] areaIds) {
            // Not supported
        }

        @Override
        public void setSampleRate(float sampleRate) {
            mOptions.sampleRate = sampleRate;
        }

        @Override
        public Object origin() {
            mOptions.flags = SubscribeFlags.EVENTS_FROM_CAR;
            return mOptions;
        }
    }

    private class HidlSubscriptionClient extends HalSubscriptionClient {
        private final HalClientCallback mCallback;

        private class VehicleCallbackImpl extends IVehicleCallback.Stub {
            @Override
            public void onPropertyEvent(ArrayList<VehiclePropValue> propValues) {
                int valueSize = propValues.size();
                HalPropValue[] values = new HalPropValue[valueSize];
                for (int i = 0; i < valueSize; i++) {
                    values[i] = new HidlPropValue(propValues.get(i));
                }
                mCallback.onPropertyEvent(values);
            }

            @Override
            public void onPropertySet(VehiclePropValue propValue) {
                // Deprecated, do nothing.
            }

            @Override
            public void onPropertySetError(int errorCode, int propId, int areaId) {
                HalPropError[] errors = new HalPropError[1];
                errors[0] = new HidlPropError(errorCode, propId, areaId);
                mCallback.onPropertySetError(errors);
            }
        }

        private final VehicleCallbackImpl mImpl;

        HidlSubscriptionClient(HalClientCallback callback) {
            mCallback = callback;
            mImpl = new VehicleCallbackImpl();
        }

        @Override
        public void subscribe(HalSubscribeOptions[] options)
                throws RemoteException {
            ArrayList<SubscribeOptions> hidlOptions = new ArrayList<>();
            for (HalSubscribeOptions option : options) {
                hidlOptions.add((SubscribeOptions) option.origin());
            }
            mVehicle.subscribe(mImpl, hidlOptions);
        }

        @Override
        public void unsubscribe(int prop)
                throws RemoteException {
            mVehicle.unsubscribe(mImpl, prop);
        }

        @Override
        public HalSubscribeOptions newSubscribeOptions() {
            return new HidlSubscribeOptions();
        }
    }

    @Override
    public boolean isAidl() {
        return false;
    }

    @Override
    public boolean isValid() {
        return mVehicle != null;
    }

    @Override
    public HalPropConfig[] getAllPropConfigs() throws RemoteException {
        ArrayList<VehiclePropConfig> hidlConfigs = mVehicle.getAllPropConfigs();
        int configSize = hidlConfigs.size();
        HalPropConfig[] configs = new HalPropConfig[configSize];
        for (int i = 0; i < configSize; i++) {
            configs[i] = new HidlPropConfig(hidlConfigs.get(i));
        }
        return configs;
    }

    private static class GetValueResult {
        public int status;
        public VehiclePropValue value;
    }

    @Override
    public HalPropValue get(HalPropValue requestedPropValue)
            throws RemoteException, IllegalStateException {
        VehiclePropValue hidlPropValue = (VehiclePropValue) requestedPropValue.origin();

        GetValueResult result = new GetValueResult();
        mVehicle.get(
                hidlPropValue,
                (s, p) -> {
                    result.status = s;
                    result.value = p;
                });

        if (result.status != StatusCode.OK) {
            throw new IllegalStateException("failed to get value for" +
                    " property: " + Integer.toString(hidlPropValue.prop) +
                    " status: " + Integer.toString(result.status));
        }

        if (result.value == null) {
            return null;
        }

        return new HidlPropValue(result.value);
    }

    @Override
    public void set(HalPropValue propValue)
            throws RemoteException, IllegalStateException {
        VehiclePropValue hidlPropValue = (VehiclePropValue) propValue.origin();
        int status = mVehicle.set(hidlPropValue);
        if (status != StatusCode.OK) {
            throw new IllegalStateException("failed to set value for" +
                    " property: " + Integer.toString(hidlPropValue.prop) +
                    " status: " + Integer.toString(status));
        }
    }

    @Override
    public HalPropValue newPropValue() {
        return new HidlPropValue();
    }

    @Override
    public HalSubscriptionClient newSubscriptionClient(HalClientCallback callback) {
        return new HidlSubscriptionClient(callback);
    }
}
