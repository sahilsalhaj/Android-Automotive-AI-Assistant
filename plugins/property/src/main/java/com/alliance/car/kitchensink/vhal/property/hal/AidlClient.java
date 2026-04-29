/*
 * Copyright (c) 2023 LG Electronics Inc.
 * SPDX-License-Identifier: LicenseRef-LGE-Proprietary
 */

package com.alliance.car.kitchensink.vhal.property.hal;

import android.car.util.concurrent.AndroidAsyncFuture;
import android.car.util.concurrent.AndroidFuture;
import android.hardware.automotive.vehicle.GetValueRequest;
import android.hardware.automotive.vehicle.GetValueRequests;
import android.hardware.automotive.vehicle.GetValueResult;
import android.hardware.automotive.vehicle.GetValueResults;
import android.hardware.automotive.vehicle.IVehicle;
import android.hardware.automotive.vehicle.IVehicleCallback;
import android.hardware.automotive.vehicle.RawPropValues;
import android.hardware.automotive.vehicle.SetValueRequest;
import android.hardware.automotive.vehicle.SetValueRequests;
import android.hardware.automotive.vehicle.SetValueResult;
import android.hardware.automotive.vehicle.SetValueResults;
import android.hardware.automotive.vehicle.StatusCode;
import android.hardware.automotive.vehicle.SubscribeOptions;
import android.hardware.automotive.vehicle.VehicleAreaConfig;
import android.hardware.automotive.vehicle.VehiclePropConfig;
import android.hardware.automotive.vehicle.VehiclePropConfigs;
import android.hardware.automotive.vehicle.VehiclePropError;
import android.hardware.automotive.vehicle.VehiclePropErrors;
import android.hardware.automotive.vehicle.VehiclePropValue;
import android.hardware.automotive.vehicle.VehiclePropValues;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.util.Log;
import android.util.LongSparseArray;

import com.android.car.internal.LargeParcelable;
import com.android.internal.annotations.GuardedBy;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

final class AidlClient extends HalClient {
    private static final String TAG = AidlClient.class.getSimpleName();

    private static final long DEFAULT_TIMEOUT_MS = 10_000;

    private IVehicle mVehicle;

    private final HandlerThread mHandlerThread;
    private final Handler mHandler;
    private final AtomicLong mRequestId = new AtomicLong(0);
    private final Object mLock = new Object();
    @GuardedBy("mLock")
    private final LongSparseArray<AndroidFuture<GetValueResult>> mPendingGetValueRequests =
            new LongSparseArray();
    @GuardedBy("mLock")
    private final LongSparseArray<AndroidFuture<SetValueResult>> mPendingSetValueRequests =
            new LongSparseArray();
    private long mTimeoutMs = DEFAULT_TIMEOUT_MS;

    private static final class AidlAreaConfig extends HalAreaConfig {
        private final VehicleAreaConfig mConfig;

        AidlAreaConfig(VehicleAreaConfig config) {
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

    private static final class AidlPropConfig extends HalPropConfig {
        private final VehiclePropConfig mConfig;

        AidlPropConfig(VehiclePropConfig config) {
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
            int size = mConfig.areaConfigs.length;
            HalAreaConfig[] areaConfigs = new HalAreaConfig[size];
            for (int i = 0; i < size; i++) {
                areaConfigs[i] = new AidlAreaConfig(mConfig.areaConfigs[i]);
            }
            return areaConfigs;
        }

        @Override
        public int[] getConfigArray() {
            return mConfig.configArray;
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

    private static final class AidlPropValue extends HalPropValue {
        private final VehiclePropValue mValue;

        AidlPropValue(VehiclePropValue value) {
            mValue = value;
            if (mValue.value == null) {
                mValue.value = new RawPropValues();
            }
            if (mValue.value.int32Values == null) {
                mValue.value.int32Values = new int[0];
            }
            if (mValue.value.floatValues == null) {
                mValue.value.floatValues = new float[0];
            }
            if (mValue.value.int64Values == null) {
                mValue.value.int64Values = new long[0];
            }
            if (mValue.value.byteValues == null) {
                mValue.value.byteValues = new byte[0];
            }
            if (mValue.value.stringValue == null) {
                mValue.value.stringValue = new String();
            }
        }

        AidlPropValue() {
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
            return mValue.value.int32Values;
        }

        @Override
        public float[] getFloatValues() {
            return mValue.value.floatValues;
        }

        @Override
        public long[] getInt64Values() {
            return mValue.value.int64Values;
        }

        @Override
        public byte[] getByteValues() {
            return mValue.value.byteValues;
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
            mValue.value.int32Values = values;
        }

        @Override
        public void setFloatValues(float[] values) {
            mValue.value.floatValues = values;
        }

        @Override
        public void setInt64Values(long[] values) {
            mValue.value.int64Values = values;
        }

        @Override
        public void setByteValues(byte[] values) {
            mValue.value.byteValues = values;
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

    private static final class AidlPropError extends HalPropError {
        private final VehiclePropError mError;

        AidlPropError(VehiclePropError error) {
            mError = error;
        }

        @Override
        public int getAreaId() {
            return mError.areaId;
        }

        @Override
        public int getPropId() {
            return mError.propId;
        }

        @Override
        public int getErrorCode() {
            return mError.errorCode;
        }
    }

    private static final class AidlSubscribeOptions extends HalSubscribeOptions {
        private final SubscribeOptions mOptions;

        AidlSubscribeOptions(SubscribeOptions options) {
            mOptions = options;
            if (mOptions.areaIds == null) {
                mOptions.areaIds = new int[0];
            }
        }

        AidlSubscribeOptions() {
            this(new SubscribeOptions());
        }

        @Override
        public int getPropId() {
            return mOptions.propId;
        }

        @Override
        public int[] getAreaIds() {
            return mOptions.areaIds;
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
            mOptions.areaIds = areaIds;
        }

        @Override
        public void setSampleRate(float sampleRate) {
            mOptions.sampleRate = sampleRate;
        }

        @Override
        public Object origin() {
            return mOptions;
        }
    }

    private class AidlSubscriptionClient extends HalSubscriptionClient {
        private final HalClientCallback mCallback;

        private class VehicleCallbackImpl extends IVehicleCallback.Stub {
            @Override
            public void onGetValues(GetValueResults responses) {
                throw new UnsupportedOperationException("onGetValues should never be called on AidlSubscriptionClient");
            }

            @Override
            public void onSetValues(SetValueResults responses) {
                throw new UnsupportedOperationException("onSetValues should never be called on AidlSubscriptionClient");
            }

            @Override
            public void onPropertyEvent(VehiclePropValues propValues, int sharedMemoryFileCount) {
                VehiclePropValues origValues = (VehiclePropValues)
                        LargeParcelable.reconstructStableAIDLParcelable(propValues, false);
                int valueSize = origValues.payloads.length;
                HalPropValue[] values = new HalPropValue[valueSize];
                for (int i = 0; i < valueSize; i++) {
                    values[i] = new AidlPropValue(origValues.payloads[i]);
                }
                mCallback.onPropertyEvent(values);
            }

            @Override
            public void onPropertySetError(VehiclePropErrors propErrors) {
                VehiclePropErrors origErrors = (VehiclePropErrors)
                        LargeParcelable.reconstructStableAIDLParcelable(propErrors, false);
                int errorSize = origErrors.payloads.length;
                HalPropError[] errors = new HalPropError[errorSize];
                for (int i = 0; i < errorSize; i++) {
                    errors[i] = new AidlPropError(origErrors.payloads[i]);
                }
                mCallback.onPropertySetError(errors);
            }

            @Override
            public String getInterfaceHash() {
                return IVehicleCallback.HASH;
            }

            @Override
            public int getInterfaceVersion() {
                return IVehicleCallback.VERSION;
            }
        }

        private final VehicleCallbackImpl mImpl;

        AidlSubscriptionClient(HalClientCallback callback) {
            mCallback = callback;
            mImpl = new VehicleCallbackImpl();
        }

        @Override
        public void subscribe(HalSubscribeOptions[] options)
                throws RemoteException {
            int optionsSize = options.length;
            SubscribeOptions[] aidlOptions = new SubscribeOptions[optionsSize];
            for (int i = 0; i < optionsSize; i++) {
                aidlOptions[i] = (SubscribeOptions) options[i].origin();
            }
            mVehicle.subscribe(mImpl, aidlOptions, 0);
        }

        @Override
        public void unsubscribe(int prop)
                throws RemoteException {
            mVehicle.unsubscribe(mImpl, new int[]{prop});
        }

        @Override
        public HalSubscribeOptions newSubscribeOptions() {
            return new AidlSubscribeOptions();
        }
    }

    private void onGetValues(GetValueResults responses) {
        GetValueResults origResponses = (GetValueResults)
                LargeParcelable.reconstructStableAIDLParcelable(responses, false);
        for (GetValueResult result : origResponses.payloads) {
            long requestId = result.requestId;
            AndroidFuture<GetValueResult> pendingRequest;
            synchronized (mLock) {
                pendingRequest = mPendingGetValueRequests.get(requestId);
                mPendingGetValueRequests.remove(requestId);
            }
            if (pendingRequest == null) {
                Log.w(TAG, "No pending request for ID: " + requestId
                        + ", possibly already timed out");
                return;
            }
            mHandler.post(() -> {
                // This might fail if the request already timed out.
                pendingRequest.complete(result);
            });
        }
    }

    private void onSetValues(SetValueResults responses) {
        SetValueResults origResponses = (SetValueResults)
                LargeParcelable.reconstructStableAIDLParcelable(responses, false);
        for (SetValueResult result : origResponses.payloads) {
            long requestId = result.requestId;
            AndroidFuture<SetValueResult> pendingRequest;
            synchronized (mLock) {
                pendingRequest = mPendingSetValueRequests.get(requestId);
                mPendingSetValueRequests.remove(requestId);
            }
            if (pendingRequest == null) {
                Log.w(TAG, "No pending request for ID: " + requestId
                        + ", possibly already timed out");
                return;
            }
            mHandler.post(() -> {
                // This might fail if the request already timed out.
                pendingRequest.complete(result);
            });
        }
    }

    private final class GetSetValuesCallback extends IVehicleCallback.Stub {
        @Override
        public void onGetValues(GetValueResults responses) throws RemoteException {
            AidlClient.this.onGetValues(responses);
        }

        @Override
        public void onSetValues(SetValueResults responses) throws RemoteException {
            AidlClient.this.onSetValues(responses);
        }

        @Override
        public void onPropertyEvent(VehiclePropValues propValues, int sharedMemoryFileCount)
                throws RemoteException {
            throw new UnsupportedOperationException(
                    "GetSetValuesCallback only support onGetValues or onSetValues");
        }

        @Override
        public void onPropertySetError(VehiclePropErrors errors) throws RemoteException {
            throw new UnsupportedOperationException(
                    "GetSetValuesCallback only support onGetValues or onSetValues");
        }

        @Override
        public String getInterfaceHash() {
            return IVehicleCallback.HASH;
        }

        @Override
        public int getInterfaceVersion() {
            return IVehicleCallback.VERSION;
        }
    }
    private final GetSetValuesCallback mGetSetValuesCallback = new GetSetValuesCallback();

    AidlClient() {
        mVehicle = IVehicle.Stub.asInterface(ServiceManager.waitForDeclaredService(
                IVehicle.DESCRIPTOR + "/default"));
        mHandlerThread = new HandlerThread(TAG);
        mHandlerThread.start();
        mHandler = new Handler(mHandlerThread.getLooper());
    }

    @Override
    public boolean isAidl() {
        return true;
    }

    @Override
    public boolean isValid() {
        return mVehicle != null;
    }

    @Override
    public HalPropConfig[] getAllPropConfigs() throws RemoteException {
        VehiclePropConfigs aidlConfigs = (VehiclePropConfigs)
                LargeParcelable.reconstructStableAIDLParcelable(
                        mVehicle.getAllPropConfigs(), false);
        int configSize = aidlConfigs.payloads.length;
        HalPropConfig[] configs = new HalPropConfig[configSize];
        for (int i = 0; i < configSize; i++) {
            configs[i] = new AidlPropConfig(aidlConfigs.payloads[i]);
        }
        return configs;
    }

    @Override
    public HalPropValue get(HalPropValue requestedPropValue)
            throws RemoteException, IllegalStateException {
        GetValueRequest request = new GetValueRequest();
        long requestId = mRequestId.getAndIncrement();

        AndroidFuture<GetValueResult> resultFuture = new AndroidFuture();
        synchronized (mLock) {
            mPendingGetValueRequests.put(requestId, resultFuture);
        }

        request.requestId = requestId;
        request.prop = (VehiclePropValue) requestedPropValue.origin();
        GetValueRequests requests = new GetValueRequests();
        requests.payloads = new GetValueRequest[]{request};
        requests = (GetValueRequests) LargeParcelable.toLargeParcelable(requests, () -> {
            GetValueRequests newRequests = new GetValueRequests();
            newRequests.payloads = new GetValueRequest[0];
            return newRequests;
        });
        mVehicle.getValues(mGetSetValuesCallback, requests);

        AndroidAsyncFuture<GetValueResult> asyncResultFuture = new AndroidAsyncFuture(resultFuture);
        try {
            GetValueResult result = asyncResultFuture.get(mTimeoutMs, TimeUnit.MILLISECONDS);
            if (result.status != StatusCode.OK) {
                throw new IllegalStateException("failed to get" +
                        " value: " + request.prop + " status: " + result.status);
            }
            if (result.prop == null) {
                return null;
            }
            return new AidlPropValue(result.prop);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); // Restore the interrupted status
            throw new IllegalStateException("thread interrupted, possibly exiting the thread");
        } catch (ExecutionException e) {
            throw new IllegalStateException("failed to resolve GetValue future, error: " + e);
        } catch (TimeoutException e) {
            synchronized (mLock) {
                mPendingGetValueRequests.remove(requestId);
            }
            throw new IllegalStateException("get value request timeout for property: " + request.prop);
        }
    }

    @Override
    public void set(HalPropValue propValue)
            throws RemoteException, IllegalStateException {
        SetValueRequest request = new SetValueRequest();
        long requestId = mRequestId.getAndIncrement();

        AndroidFuture<SetValueResult> resultFuture = new AndroidFuture();
        synchronized (mLock) {
            mPendingSetValueRequests.put(requestId, resultFuture);
        }

        request.requestId = requestId;
        request.value = (VehiclePropValue) propValue.origin();
        SetValueRequests requests = new SetValueRequests();
        requests.payloads = new SetValueRequest[]{request};
        requests = (SetValueRequests) LargeParcelable.toLargeParcelable(requests, () -> {
            SetValueRequests newRequests = new SetValueRequests();
            newRequests.payloads = new SetValueRequest[0];
            return newRequests;
        });

        mVehicle.setValues(mGetSetValuesCallback, requests);

        AndroidAsyncFuture<SetValueResult> asyncResultFuture = new AndroidAsyncFuture(resultFuture);
        try {
            SetValueResult result = asyncResultFuture.get(mTimeoutMs, TimeUnit.MILLISECONDS);
            if (result.status != StatusCode.OK) {
                throw new IllegalStateException("failed to set" +
                        " value: " + request.value + " status: " + result.status);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); // Restore the interrupted status
            throw new IllegalStateException("thread interrupted, possibly exiting the thread");
        } catch (ExecutionException e) {
            throw new IllegalStateException("failed to resolve SetValue future, error: " + e);
        } catch (TimeoutException e) {
            synchronized (mLock) {
                mPendingSetValueRequests.remove(requestId);
            }
            throw new IllegalStateException("set value request timeout for property: " + request.value);
        }
    }

    @Override
    public HalPropValue newPropValue() {
        return new AidlPropValue();
    }

    @Override
    public HalSubscriptionClient newSubscriptionClient(HalClientCallback callback) {
        return new AidlSubscriptionClient(callback);
    }
}
