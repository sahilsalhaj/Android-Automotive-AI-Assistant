/*
 * Copyright (c) 2023 LG Electronics Inc.
 * SPDX-License-Identifier: LicenseRef-LGE-Proprietary
 */

package com.alliance.car.kitchensink.vhal.property.hal;

import android.os.RemoteException;

public abstract class HalClient {
    public abstract boolean isAidl();

    public abstract boolean isValid();

    public abstract HalPropConfig[] getAllPropConfigs()
            throws RemoteException;

    public abstract HalPropValue get(HalPropValue requestedPropValue)
            throws RemoteException, IllegalStateException;

    public abstract void set(HalPropValue propValue)
            throws RemoteException, IllegalStateException;

    public abstract HalPropValue newPropValue();

    public abstract HalSubscriptionClient newSubscriptionClient(HalClientCallback callback);
}
