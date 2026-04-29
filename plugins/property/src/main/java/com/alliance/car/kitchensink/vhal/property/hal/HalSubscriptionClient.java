/*
 * Copyright (c) 2023 LG Electronics Inc.
 * SPDX-License-Identifier: LicenseRef-LGE-Proprietary
 */

package com.alliance.car.kitchensink.vhal.property.hal;

import android.os.RemoteException;

public abstract class HalSubscriptionClient {
    public abstract void subscribe(HalSubscribeOptions[] options)
            throws RemoteException, IllegalStateException;

    public abstract void unsubscribe(int prop)
            throws RemoteException, IllegalStateException;

    public abstract HalSubscribeOptions newSubscribeOptions();
}
