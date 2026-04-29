/*
 * Copyright (c) 2021 LG Electronics Inc.
 * SPDX-License-Identifier: LicenseRef-LGE-Proprietary
 */

package com.alliance.car.kitchensink.base;

import android.content.Context;

import androidx.fragment.app.Fragment;

public abstract class AllianceFragmentBase extends Fragment {
    protected Context mContext;

    public AllianceFragmentBase(Context context) {
        super();
        mContext = context;
    }

    public abstract void setHelper(AllianceKitchenSinkHelper helper);

    public abstract String getMenuItemName();

    public String getServiceName() {
        return null;
    }
}
