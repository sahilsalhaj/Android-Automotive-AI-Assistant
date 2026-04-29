/*
 * Copyright (c) 2021 LG Electronics Inc.
 * SPDX-License-Identifier: LicenseRef-LGE-Proprietary
 */

package com.alliance.car.kitchensink.vhal.property;

import static java.lang.Integer.toHexString;

import android.content.Context;
import android.graphics.Color;
import android.hardware.automotive.vehicle.StatusCode;
import android.hardware.automotive.vehicle.VehicleArea;
import android.hardware.automotive.vehicle.VehiclePropertyAccess;
import android.hardware.automotive.vehicle.VehiclePropertyGroup;
import android.hardware.automotive.vehicle.VehiclePropertyStatus;
import android.hardware.automotive.vehicle.VehiclePropertyType;
import android.os.Bundle;
import android.os.RemoteException;
import android.text.InputType;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.AdapterView.OnItemSelectedListener;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

import com.alliance.car.kitchensink.base.AllianceFragmentBase;
import com.alliance.car.kitchensink.base.AllianceKitchenSinkHelper;
import com.alliance.car.kitchensink.vhal.property.hal.HalClient;
import com.alliance.car.kitchensink.vhal.property.hal.HalClientCallback;
import com.alliance.car.kitchensink.vhal.property.hal.HalPropError;
import com.alliance.car.kitchensink.vhal.property.hal.HalPropValue;
import com.alliance.car.kitchensink.vhal.property.hal.HalSubscribeOptions;
import com.alliance.car.kitchensink.vhal.property.hal.HalSubscriptionClient;
import com.alliance.car.kitchensink.vhal.property.hal.HalUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedList;
import java.util.List;
import java.util.stream.Collectors;

public class PropertyTestFragment extends AllianceFragmentBase implements OnItemSelectedListener, AdapterView.OnItemClickListener {
    private static final String TAG = PropertyTestFragment.class.getSimpleName();

    private HalClient mVehicle;
    private HalSubscriptionClient mSubscription;

    private List<PropertyInfo> mPropInfo = null;
    private List<String> mPropIdList = new ArrayList();
    private boolean searchType;
    private Spinner mPropertyId;
    private AutoCompleteTextView mPropertySearch;
    private Spinner mAreaId;
    private EditText mSetPropertyValue;

    //Property Details
    private TextView mTvPropertyName;
    private TextView mTvPropertyId;
    private TextView mTvPropertyType;
    private TextView mTvPropertyGroup;
    private TextView mTvPropertyStatus;
    private TextView mtvPropertyAccess;
    private TextView mTvPropertyAreaId;
    private TextView mTvPropertyValue;
    private TextView mVehicleArea;
    private TextView mTvLogMessage;

    private ScrollView mSvLog;
    private Button subscribeOn;
    private Button subscribeOff;
    private Switch mSwitchPropId;
    SpannableStringBuilder logBuilder = new SpannableStringBuilder();
    private InputMethodManager inputMethodManager;

    private HalPropValue mVehiclePropValue;
    private int mGetStatus = StatusCode.OK;

    public PropertyTestFragment() {
        super(null);
    }

    public PropertyTestFragment(Context context) {
        super(context);
    }

    @Override
    public void setHelper(AllianceKitchenSinkHelper helper) {

    }

    @Override
    public String getMenuItemName() {
        return "VHAL-Property";
    }

    private final HalClientCallback mPropertyEventHandler = new HalClientCallback() {
        @Override
        public void onPropertyEvent(HalPropValue[] propValues) {
            Log.i(TAG, "Property Event : " + propValues);

            new Thread(new Runnable() {
                @Override
                public void run() {
                    getActivity().runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            SpannableStringBuilder builder = new SpannableStringBuilder();
                            for (HalPropValue propValue : propValues) {
                                builder.append("Event => [ " + mPropInfo.get(mPropIdList.indexOf(toHexString(propValue.getPropId()))) + " ]\n"
                                        + "Timestamp : " + propValue.getTimestamp() + "\t\tStatus : " + PropertyUtil.getVehiclePropertyStatus(propValue.getStatus())
                                        + "\nPropId : 0x" + toHexString(propValue.getPropId()) + "\t\tAreaId : 0x" + toHexString(propValue.getAreaId()) + "\t\t");
                                builder.append(" Value : " + toPropValueString(propValue) + "\n");
                            }
                            builder.setSpan(new ForegroundColorSpan(Color.RED), 0, builder.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                            logBuilder.append(builder);
                            setLogMessage(logBuilder);
                        }
                    });
                }
            }).start();
        }

        @Override
        public void onPropertySetError(HalPropError[] errors) {
        }
    };

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mVehicle = HalUtils.getClient();
        mSubscription = mVehicle.newSubscriptionClient(mPropertyEventHandler);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.property_fragment_main, container, false);
        inputMethodManager = (InputMethodManager) getActivity().getSystemService(Context.INPUT_METHOD_SERVICE);

        mPropertyId = view.findViewById(R.id.sPropertyId);
        mPropertySearch = view.findViewById(R.id.acSearch);
        mAreaId = view.findViewById(R.id.sAreaIds);
        mTvPropertyName = view.findViewById(R.id.tvPropertyName);
        mTvPropertyId = view.findViewById(R.id.tvPropertyId);
        mTvPropertyType = view.findViewById(R.id.tvPropertyType);
        mTvPropertyStatus = view.findViewById(R.id.tvPropertyStatus);
        mTvPropertyAreaId = view.findViewById(R.id.tvPropertyAreaId);
        mVehicleArea = view.findViewById(R.id.tvVehicleArea);
        mTvPropertyGroup = view.findViewById(R.id.tvPropertyGroup);
        mtvPropertyAccess = view.findViewById(R.id.tvPropertyAccess);
        mTvPropertyValue = view.findViewById(R.id.tvPropertyValue);
        mSetPropertyValue = view.findViewById(R.id.etSetPropertyValue);
        mTvLogMessage = view.findViewById(R.id.tvLogMessage);
        subscribeOn = view.findViewById(R.id.bSubscribeOn);
        subscribeOff = view.findViewById(R.id.bSubscribeOff);
        mSwitchPropId = view.findViewById(R.id.swPropid);
        mSvLog = view.findViewById(R.id.svLog);

        logBuilder.append("Vehicle HAL Mode = " + (mVehicle.isAidl() ? "AIDL" : "HIDL") + "\n");
        setLogMessage(logBuilder);

        subscribeOn.setBackgroundColor(Color.LTGRAY);
        subscribeOff.setBackgroundColor(Color.LTGRAY);

        populateConfigList();

        if (mPropInfo != null) {
            ArrayAdapter<PropertyInfo> adapterSpinner =
                    new ArrayAdapter<PropertyInfo>(getActivity(), android.R.layout.simple_spinner_item, mPropInfo);
            ArrayAdapter<PropertyInfo> adapterSearch =
                    new ArrayAdapter(getActivity(), android.R.layout.simple_list_item_1, mPropInfo);
            ArrayAdapter<Integer> adapterPropSearch =
                    new ArrayAdapter(getActivity(), android.R.layout.simple_list_item_1, mPropIdList);

            mPropertyId.setAdapter(adapterSpinner);
            mPropertyId.setOnItemSelectedListener(this);

            mPropertySearch.setThreshold(1);
            mPropertySearch.setAdapter(adapterSearch);
            mPropertySearch.setOnItemClickListener(this);

            mSwitchPropId.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton compoundButton, boolean isChecked) {
                    if (isChecked) {
                        mPropertySearch.setAdapter(adapterPropSearch);
                        mPropertySearch.setHint("Property Id Search");
                    } else {
                        mPropertySearch.setAdapter(adapterSearch);
                        mPropertySearch.setHint("Property Name Search");
                    }
                    searchType = isChecked;
                }
            });
        }

        //Configure Get Property Listener
        Button getProperty = view.findViewById(R.id.bGetProperty);
        getProperty.setOnClickListener(v -> {
            PropertyInfo info = (PropertyInfo) mPropertyId.getSelectedItem();
            if (info == null) {
                Log.e(TAG, "No items selected.");
                return;
            }
            SpannableStringBuilder builder = new SpannableStringBuilder();
            if (info != null) {
                try {
                    getPropertyDetails(info);
                    builder.append("Get Property  [ " + info.mName + " ]\n");
                    if (mVehiclePropValue.getStatus() != VehiclePropertyStatus.AVAILABLE) {
                        builder.append("Error Code  [ " + PropertyUtil.getStatusCode(mGetStatus) + " ]\n");
                        builder.setSpan(new ForegroundColorSpan(Color.RED), 0, builder.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    } else {
                        builder.setSpan(new ForegroundColorSpan(Color.BLACK), 0, builder.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    logBuilder.append(builder);
                    setLogMessage(logBuilder);
                } catch (Exception e) {
                    builder.append("Failed to get property 0x" + toHexString(info.mPropId) + "\n");
                    builder.setSpan(new ForegroundColorSpan(Color.RED), 0, builder.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    logBuilder.append(builder);
                    setLogMessage(logBuilder);
                    Log.e(TAG, "Failed to get property", e);
                }
            }
        });

        //Configure Set Property Listener
        Button setProperty = view.findViewById(R.id.bSetProperty);
        setProperty.setOnClickListener(v -> {
            if (mAreaId.getSelectedItem() == null) {
                Log.e(TAG, "No areaIds selected.");
                return;
            }
            String valueString = mSetPropertyValue.getText().toString();
            int areaId = Integer.decode(mAreaId.getSelectedItem().toString());
            mVehiclePropValue.setAreaId(areaId);
            String vecString;
            try {
                switch (mVehiclePropValue.getPropId() & VehiclePropertyType.MASK) {
                    case VehiclePropertyType.BOOLEAN:
                        mVehiclePropValue.setInt32Values(new int[]{Boolean.parseBoolean(valueString) ? 1 : 0});
                        mVehicle.set(mVehiclePropValue);
                        break;
                    case VehiclePropertyType.INT32:
                        mVehiclePropValue.setInt32Values(new int[]{Integer.parseInt(valueString)});
                        mVehicle.set(mVehiclePropValue);
                        break;
                    case VehiclePropertyType.FLOAT:
                        mVehiclePropValue.setFloatValues(new float[]{Float.parseFloat(valueString)});
                        mVehicle.set(mVehiclePropValue);
                        break;
                    case VehiclePropertyType.INT64:
                        mVehiclePropValue.setInt64Values(new long[]{Long.parseLong(valueString)});
                        mVehicle.set(mVehiclePropValue);
                        break;
                    case VehiclePropertyType.INT32_VEC:
                        vecString = valueString.replaceAll("[^-?0-9]+", " ");
                        List<String> intList = new ArrayList<>(Arrays.asList(vecString.trim().split(" ")));
                        int[] intArray = new int[intList.size()];
                        for (int i = 0; i < intArray.length; i++) {
                            intArray[i] = Integer.decode(intList.get(i));
                        }
                        mVehiclePropValue.setInt32Values(intArray);
                        mVehicle.set(mVehiclePropValue);
                        break;
                    case VehiclePropertyType.FLOAT_VEC:
                        vecString = valueString.replaceAll("[^-?.?0-9]+", " ");
                        List<String> floatList = new ArrayList<>(Arrays.asList(vecString.trim().split(" ")));
                        float[] floatArray = new float[floatList.size()];
                        for (int i = 0; i < floatArray.length; i++) {
                            floatArray[i] = Float.parseFloat(floatList.get(i));
                        }
                        mVehiclePropValue.setFloatValues(floatArray);
                        mVehicle.set(mVehiclePropValue);
                        break;
                    case VehiclePropertyType.INT64_VEC:
                        vecString = valueString.replaceAll("[^-?0-9]+", " ");
                        List<String> longList = new ArrayList<>(Arrays.asList(vecString.trim().split(" ")));
                        long[] longArray = new long[longList.size()];
                        for (int i = 0; i < longArray.length; i++) {
                            longArray[i] = Long.decode(longList.get(i));
                        }
                        mVehiclePropValue.setInt64Values(longArray);
                        mVehicle.set(mVehiclePropValue);
                        break;
                    case VehiclePropertyType.STRING:
                        mVehiclePropValue.setStringValue(valueString);
                        mVehicle.set(mVehiclePropValue);
                        break;
                    case VehiclePropertyType.BYTES:
                        vecString = valueString.replaceAll("[^-?0-9a-fA-F]+", "");
                        mVehiclePropValue.setByteValues(hexStringToByteArray(vecString));
                        mVehicle.set(mVehiclePropValue);
                        break;
                    default:
                        break;
                }
                inputMethodManager.hideSoftInputFromWindow(mSetPropertyValue.getWindowToken(), 0);
                setPropertyValue(mVehiclePropValue);
            } catch (Exception e) {
                SpannableStringBuilder builder = new SpannableStringBuilder();
                builder.append("Failed to set property 0x" + toHexString(mVehiclePropValue.getPropId()) + " (Input value : " + valueString + ")\n");
                builder.setSpan(new ForegroundColorSpan(Color.RED), 0, builder.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                logBuilder.append(builder);
                setLogMessage(logBuilder);
                Log.e(TAG, "Failed to set property", e);
            }
        });

        subscribeOn.setOnClickListener(v -> {
            propertySubscribe();
        });

        subscribeOff.setOnClickListener(v -> {
            propertyUnsubscribe();
        });

        Button clearLog = view.findViewById(R.id.bClearLog);
        clearLog.setOnClickListener(v -> {
            clearLogMessage();
        });

        return view;
    }

    private void populateConfigList() {
        try {
            mPropInfo = Arrays.stream(mVehicle.getAllPropConfigs())
                    .map(PropertyInfo::new)
                    .sorted()
                    .collect(Collectors.toList());

            for (PropertyInfo info : mPropInfo) {
                mPropIdList.add(toHexString(info.mPropId));
            }
        } catch (Exception e) {
            Log.e(TAG, "Unhandled excetion in populateConfigList: ", e);
        }
    }

    private String toPropValueString(HalPropValue propValue) {
        switch (propValue.getPropId() & VehiclePropertyType.MASK) {
            case VehiclePropertyType.BOOLEAN:
                if(propValue.getInt32Values().length > 0) {
                    return ((int) propValue.getInt32Values()[0] == 1 ? "TRUE" : "FALSE");
                }
                break;
            case VehiclePropertyType.INT32:
                if(propValue.getInt32Values().length > 0) {
                    return ("" + (int) propValue.getInt32Values()[0]);
                }
                break;
            case VehiclePropertyType.INT32_VEC:
                return Arrays.toString(propValue.getInt32Values());
            case VehiclePropertyType.FLOAT:
                if(propValue.getFloatValues().length > 0) {
                    return ("" + (float) propValue.getFloatValues()[0]);
                }
                break;
            case VehiclePropertyType.FLOAT_VEC:
                return Arrays.toString(propValue.getFloatValues());
            case VehiclePropertyType.INT64:
            case VehiclePropertyType.INT64_VEC:
                return Arrays.toString(propValue.getInt64Values());
            case VehiclePropertyType.STRING:
                return propValue.getStringValue();
            case VehiclePropertyType.BYTES:
                // return byteArrayToHexString(propValue.getByteValues());
                return Arrays.toString(propValue.getByteValues());
            default:
                Log.e(TAG, (propValue.getPropId() & VehiclePropertyType.MASK) + "is not supported");
        }
        return "X";
    }

    private void getPropertyDetails(PropertyInfo info) {
        if (info == null) {
            Log.e(TAG, "PropertyInfo is null");
            return;
        }
        int areaId = Integer.decode(mAreaId.getSelectedItem().toString());
        int type = info.mPropId & VehiclePropertyType.MASK;
        int group = info.mPropId & VehiclePropertyGroup.MASK;
        int vehicleArea = info.mPropId & VehicleArea.MASK;
        mVehiclePropValue = createPropValue(info.mPropId, areaId, info.mConfig.getAccess()); 
        mTvPropertyName.setText("Name: \t\t" + info.mName);
        mTvPropertyId.setText("PropID: \t0x" + toHexString(info.mPropId));
        mTvPropertyAreaId.setText("AreaID: \t0x" + toHexString(areaId));
        mVehicleArea.setText("V_Area: \t" + PropertyUtil.getVehicleArea(vehicleArea));
        mTvPropertyStatus.setText("Status: \t" + PropertyUtil.getVehiclePropertyStatus(mVehiclePropValue.getStatus()));
        mTvPropertyGroup.setText("Group: \t\t" + PropertyUtil.getVehiclePropertyGroup(group));
        mtvPropertyAccess.setText("Access: \t" + PropertyUtil.getVehiclePropertyAccess(info.mConfig.getAccess()));
        mTvPropertyType.setText("Type: \t\t" + PropertyUtil.getVehiclePropertyType(type));
        mTvPropertyValue.setText("Value: \t\t" + toPropValueString(mVehiclePropValue));

        updateInputEditType(type);
    }

    private void setPropertyValue(HalPropValue propValue) {
        mSetPropertyValue.setText("");
        SpannableStringBuilder builder = new SpannableStringBuilder();
        builder.append("Set Property Value " + toPropValueString(propValue) + "\n");
        builder.setSpan(new ForegroundColorSpan(Color.BLUE), 0, builder.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        logBuilder.append(builder);
        setLogMessage(logBuilder);
    }

    private void clearPropertyDetails() {
        mTvPropertyName.setText("Name:");
        mTvPropertyId.setText("ID:");
        mTvPropertyType.setText("Type:");
        mTvPropertyStatus.setText("Status:");
        mTvPropertyAreaId.setText("AreaID:");
        mTvPropertyValue.setText("Value:");
    }

    private void setLogMessage(SpannableStringBuilder msg) {
        mTvLogMessage.setText(msg);

        mSvLog.post(new Runnable() {
            @Override
            public void run() {
                mSvLog.fullScroll(View.FOCUS_DOWN);
                mSvLog.clearFocus();
            }
        });
    }

    private void clearLogMessage() {
        logBuilder.clear();
        logBuilder.clearSpans();
        mTvLogMessage.setText(logBuilder);
    }

    private HalPropValue createPropValue(int propId, int areaId, int propAccess) {
        HalPropValue propertyValue = mVehicle.newPropValue();
        propertyValue.setPropId(propId);
        propertyValue.setAreaId(areaId);
        if(propAccess != 2) {//READ, READ_WRITE
            return getPropValue(propertyValue);
        } else {//WRITE
            propertyValue.setStatus(VehiclePropertyStatus.AVAILABLE);
        }
        return propertyValue;
    }

    private HalPropValue getPropValue(HalPropValue requestedPropValue) {
        try {
            return mVehicle.get(requestedPropValue);
        } catch (RemoteException e) {
            Log.w(TAG, "attempt to read VHAL property " + requestedPropValue.getPropId() + " caused RemoteException: ", e);
        }
        return null;
    }

    private void propertySubscribe() {
        PropertyInfo info = (PropertyInfo) mPropertyId.getSelectedItem();
        if (info == null) {
            Log.e(TAG, "No items selected.");
            return;
        }

        HalSubscribeOptions[] options = new HalSubscribeOptions[1];
        options[0] = mSubscription.newSubscribeOptions();
        options[0].setPropId(info.mPropId);

        try {
            mSubscription.subscribe(options);

            info.isSubscribe = true;
            subscribeOn.setBackgroundColor(Color.RED);
            subscribeOff.setBackgroundColor(Color.LTGRAY);
        } catch (RemoteException e) {
            Log.e(TAG, "failed to subscribe event", e);
        }
    }

    private void propertyUnsubscribe() {
        PropertyInfo info = (PropertyInfo) mPropertyId.getSelectedItem();
        if (info == null) {
            Log.e(TAG, "No items selected.");
            return;
        }

        try {
            mSubscription.unsubscribe(info.mPropId);

            info.isSubscribe = false;
            subscribeOff.setBackgroundColor(Color.RED);
            subscribeOn.setBackgroundColor(Color.LTGRAY);
        } catch (RemoteException e) {
            Log.e(TAG, "failed to subscribe event", e);
        }
    }

    private void updateInputEditType(int type) {
        mSetPropertyValue.setText("");
        switch (type) {
            case VehiclePropertyType.BOOLEAN:
                mSetPropertyValue.setHint("Enter 'true' or 'false'");
                mSetPropertyValue.setInputType(InputType.TYPE_CLASS_TEXT);
                break;
            case VehiclePropertyType.FLOAT:
                mSetPropertyValue.setHint("Enter Float number (e.g.  :  1.0)");
                mSetPropertyValue.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                break;
            case VehiclePropertyType.INT32:
                mSetPropertyValue.setHint("Enter Integer number (e.g.  :  1)");
                mSetPropertyValue.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_NORMAL);
                break;
            case VehiclePropertyType.INT64:
                mSetPropertyValue.setHint("Enter Long number (e.g.  :  1)");
                mSetPropertyValue.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                break;
            case VehiclePropertyType.FLOAT_VEC:
                mSetPropertyValue.setHint("Enter Float number (e.g.  :  1.5,2.6,3.7)");
                mSetPropertyValue.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_CLASS_TEXT);
                break;
            case VehiclePropertyType.INT32_VEC:
                mSetPropertyValue.setHint("Enter Integer number (e.g.  :  1,2,3 or 1/2/3 ...)");
                mSetPropertyValue.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_CLASS_TEXT);
                break;
            case VehiclePropertyType.INT64_VEC:
                mSetPropertyValue.setHint("Enter Long number (e.g.  :  1,2,3 or 1/2/3 ...)");
                mSetPropertyValue.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_CLASS_TEXT);
                break;
            case VehiclePropertyType.BYTES:
                mSetPropertyValue.setHint("Enter Bytes (e.g.  :  01,02,03) <= 0x01, 0x02, 0x03");
                mSetPropertyValue.setInputType(InputType.TYPE_CLASS_TEXT);
                break;
            case VehiclePropertyType.STRING:
                mSetPropertyValue.setHint("Enter String (e.g.  :  Value)");
                mSetPropertyValue.setInputType(InputType.TYPE_CLASS_TEXT);
                break;
            default:
                mSetPropertyValue.setHint("Enter Input Value");
                mSetPropertyValue.setInputType(InputType.TYPE_CLASS_TEXT);
                break;
        }
    }

    @Override
    public void onItemClick(AdapterView<?> adapterView, View view, int i, long l) {
        inputMethodManager.hideSoftInputFromWindow(mPropertySearch.getWindowToken(), 0);

        if (searchType) {
            String propId = (String) adapterView.getItemAtPosition(i);
            mPropertyId.setSelection(mPropIdList.indexOf(propId));
        } else {
            PropertyInfo info = (PropertyInfo) adapterView.getItemAtPosition(i);
            mPropertyId.setSelection(mPropInfo.indexOf(info));
        }

        mPropertySearch.clearFocus();
        mPropertySearch.setText("");
    }

    // Spinner callbacks
    public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
        inputMethodManager.hideSoftInputFromWindow(mSetPropertyValue.getWindowToken(), 0);
        PropertyInfo info = (PropertyInfo) parent.getItemAtPosition(pos);
        if (info != null) {
            int[] areaIds = info.getAreaIds();
            List<String> areaString = new LinkedList<String>();
            if (areaIds.length == 0) {
                areaString.add("0x0");
            } else {
                for (int areaId : areaIds) {
                    areaString.add("0x" + toHexString(areaId));
                }
            }

            ArrayAdapter<String> adapter =
                    new ArrayAdapter<String>(getActivity(), android.R.layout.simple_spinner_item,
                            areaString);
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            mAreaId.setAdapter(adapter);

            try {
                getPropertyDetails(info);
            } catch (Exception e) {
                SpannableStringBuilder builder = new SpannableStringBuilder();
                builder.append("Failed to get property 0x" + toHexString(info.mPropId) + "\n");
                builder.setSpan(new ForegroundColorSpan(Color.RED), 0, builder.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                logBuilder.append(builder);
                setLogMessage(logBuilder);
                Log.e(TAG, "Failed to get property", e);
            }

            SpannableStringBuilder builder = new SpannableStringBuilder();
            builder.append("Property  [ " + info.mName + " ]\n");
            builder.setSpan(new ForegroundColorSpan(Color.BLACK), 0, builder.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            logBuilder.append(builder);
            setLogMessage(logBuilder);

            if (info.isSubscribe) {
                subscribeOn.setBackgroundColor(Color.RED);
                subscribeOff.setBackgroundColor(Color.LTGRAY);
            } else {
                subscribeOn.setBackgroundColor(Color.LTGRAY);
                subscribeOff.setBackgroundColor(Color.RED);
            }
        }
    }

    public void onNothingSelected(AdapterView<?> parent) {
        // Another interface callback
    }

    private static byte[] hexStringToByteArray(String in) {
        try {
            ArrayList<Byte> tmp = new ArrayList<Byte>();
            int len = in.length();
            if (len % 2 != 0) {
                throw new IllegalArgumentException("Input string must have an even length");
            }
            for (int i = 0; i < len; i += 2) {
                tmp.add((byte) ((Character.digit(in.charAt(i), 16) << 4)
                        + Character.digit(in.charAt(i + 1), 16)));
            }

            byte[] out = new byte[tmp.size()];
            for (int i = 0; i < out.length; i++) {
                out[i] = tmp.get(i);
            }
            return out;
        } catch (IllegalArgumentException e) {
            // Handle the exception, e.g., log it or return a default value
            System.err.println("Error: " + e.getMessage());
            return new byte[0]; // Return an empty byte array as a fallback
        }
    }

    private static String byteArrayToHexString(ArrayList<Byte> bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            sb.append(String.format("%02X", b & 0xff));
        }
        return sb.toString();
    }
}
