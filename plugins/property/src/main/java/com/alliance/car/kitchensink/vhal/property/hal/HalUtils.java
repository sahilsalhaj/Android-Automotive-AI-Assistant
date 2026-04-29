/*
 * Copyright (c) 2023 LG Electronics Inc.
 * SPDX-License-Identifier: LicenseRef-LGE-Proprietary
 */

package com.alliance.car.kitchensink.vhal.property.hal;

import java.util.ArrayList;
import java.util.List;

public final class HalUtils {
    public static int[] toIntArray(List<Integer> list) {
        int size = list.size();
        int[] array = new int[size];
        for (int i = 0; i < size; ++i) {
            array[i] = list.get(i);
        }
        return array;
    }

    public static float[] toFloatArray(List<Float> list) {
        int size = list.size();
        float[] array = new float[size];
        for (int i = 0; i < size; ++i) {
            array[i] = list.get(i);
        }
        return array;
    }

    public static long[] toLongArray(List<Long> list) {
        int size = list.size();
        long[] array = new long[size];
        for (int i = 0; i < size; ++i) {
            array[i] = list.get(i);
        }
        return array;
    }

    public static byte[] toByteArray(List<Byte> list) {
        int size = list.size();
        byte[] array = new byte[size];
        for (int i = 0; i < size; ++i) {
            array[i] = list.get(i);
        }
        return array;
    }

    public static ArrayList<Integer> toIntList(int[] int32Array) {
        ArrayList<Integer> int32Values = new ArrayList<Integer>(int32Array.length);
        for (int v : int32Array) {
            int32Values.add(v);
        }
        return int32Values;
    }

    public static ArrayList<Float> toFloatList(float[] floatArray) {
        ArrayList<Float> floatValues = new ArrayList<Float>(floatArray.length);
        for (float v : floatArray) {
            floatValues.add(v);
        }
        return floatValues;
    }

    public static ArrayList<Long> toLongList(long[] int64Array) {
        ArrayList<Long> int64Values = new ArrayList<Long>(int64Array.length);
        for (long v : int64Array) {
            int64Values.add(v);
        }
        return int64Values;
    }

    public static ArrayList<Byte> toByteList(byte[] byteArray) {
        ArrayList<Byte> byteValues = new ArrayList<Byte>(byteArray.length);
        for (byte v : byteArray) {
            byteValues.add(v);
        }
        return byteValues;
    }

    private static HalClient sHalClient;

    public static HalClient getClient() throws IllegalStateException {
        if (sHalClient != null && sHalClient.isValid()) {
            return sHalClient;
        }

        HalClient client;

        client = new AidlClient();
        if (client.isValid()) {
            sHalClient = client;
            return client;
        }

        client = new HidlClient();
        if (client.isValid()) {
            sHalClient = client;
            return client;
        }

        throw new IllegalStateException("Vehicle HAL service is not available.");
    }
}
