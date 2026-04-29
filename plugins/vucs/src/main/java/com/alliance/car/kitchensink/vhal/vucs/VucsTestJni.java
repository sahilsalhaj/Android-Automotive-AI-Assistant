/*
 * Copyright (c) 2021 LG Electronics Inc.
 * SPDX-License-Identifier: LicenseRef-LGE-Proprietary
 */

package com.alliance.car.kitchensink.vhal.vucs;

public class VucsTestJni {
    private static final String TAG = VucsTestJni.class.getSimpleName();

    static {
        System.loadLibrary("vucstestjni");
    }

    public interface MessageManagerCallback {
        void onMessage(int id, byte[] data);
    }
    private static MessageManagerCallback sMessageManagerCallback = null;

    public static void setMessageManagerCallback(MessageManagerCallback callback) {
        sMessageManagerCallback = callback;
    }

    public static void MessageManagerCallback_onMessage(int id, byte[] data) {
        if (sMessageManagerCallback == null) {
            return;
        }
        sMessageManagerCallback.onMessage(id, data);
    }

    public static native boolean MessageManager_registerCallback(int id);
    public static native boolean MessageManager_unregisterCallback(int id);
    public static native boolean MessageManager_sendMessage(int id, byte[] data);
}
