/*
 * Copyright (c) 2021 LG Electronics Inc.
 * SPDX-License-Identifier: LicenseRef-LGE-Proprietary
 */

package com.alliance.car.kitchensink.vhal.vucs;

import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import com.alliance.car.kitchensink.base.AllianceFragmentBase;
import com.alliance.car.kitchensink.base.AllianceKitchenSinkHelper;

public class VucsTestFragment extends AllianceFragmentBase {
    private static final String TAG = VucsTestFragment.class.getSimpleName();

    private EditText mSetMessageId;
    private EditText mSetData;
    private EditText mSetRegisterId;
    private TextView mTvLogMessage;

    SpannableStringBuilder logBuilder = new SpannableStringBuilder();

    public VucsTestFragment() {
        super(null);
    }

    public VucsTestFragment(Context context) {
        super(context);
    }

    @Override
    public void setHelper(AllianceKitchenSinkHelper helper) {

    }

    @Override
    public String getMenuItemName() {
        return "VHAL-VucServer";
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        VucsTestJni.setMessageManagerCallback(new VucsTestJni.MessageManagerCallback() {
            @Override
            public void onMessage(int id, byte[] data) {
                Log.d(TAG, "##### onMessage " + id + " : " + byteArrayToHexString(data));
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        getActivity().runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                SpannableStringBuilder builder = new SpannableStringBuilder("Recv Vuc Message \t\t ID : " + id + " || Data : " + byteArrayToHexString(data) + "\n");
                                builder.setSpan(new ForegroundColorSpan(Color.RED), 0,builder.length() , Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                                logBuilder.append(builder);
                                mTvLogMessage.setText(logBuilder);
                            }
                        });
                    }
                }).start();
            }
        });
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.vucs_fragment_main, container, false);

        mSetMessageId = view.findViewById(R.id.etSetMessageId);
        mSetData = view.findViewById(R.id.etSetData);
        mSetRegisterId = view.findViewById((R.id.etSetRegisterId));
        mTvLogMessage = view.findViewById(R.id.tvLogMessage);

        Button setRegister = view.findViewById(R.id.bSetRegister);
        setRegister.setOnClickListener(v -> {
            SpannableStringBuilder builder = new SpannableStringBuilder();
            if (mSetRegisterId.getText().toString().length() == 0) {
                builder.append("Input Register ID \n");
                builder.setSpan(new ForegroundColorSpan(Color.BLACK), 0,builder.length() , Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                logBuilder.append(builder);
                mTvLogMessage.setText(logBuilder);
            } else {
                int registerId = Integer.parseInt(mSetRegisterId.getText().toString());

                Log.i(TAG, "RegisterCallback ID : " + registerId);
                builder.append("Register Callback \t\t ID : " + registerId + "\n");
                builder.setSpan(new ForegroundColorSpan(Color.BLACK), 0,builder.length() , Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                logBuilder.append(builder);
                mTvLogMessage.setText(logBuilder);
                VucsTestJni.MessageManager_registerCallback(registerId);
            }
        });

        Button setUnregister = view.findViewById(R.id.bSetUnRegister);
        setUnregister.setOnClickListener(v -> {
            SpannableStringBuilder builder = new SpannableStringBuilder();
            if (mSetRegisterId.getText().toString().length() == 0) {
                builder.append("Input Unregister ID \n");
                builder.setSpan(new ForegroundColorSpan(Color.BLACK), 0,builder.length() , Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                logBuilder.append(builder);
                mTvLogMessage.setText(logBuilder);
            } else {
                int unRegisterId = Integer.parseInt(mSetRegisterId.getText().toString());

                Log.i(TAG, "UnregisterCallback ID : " + unRegisterId);
                builder.append("Unregister Callback \t\t ID : " + unRegisterId + "\n");
                builder.setSpan(new ForegroundColorSpan(Color.BLACK), 0,builder.length() , Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                logBuilder.append(builder);
                mTvLogMessage.setText(logBuilder);
                VucsTestJni.MessageManager_unregisterCallback(unRegisterId);
            }
        });

        Button send = view.findViewById(R.id.bSend);
        send.setOnClickListener(v -> {
            SpannableStringBuilder builder = new SpannableStringBuilder();
            if (mSetMessageId.getText().toString().length() == 0) {
                builder.append("Input Message ID \n");
                builder.setSpan(new ForegroundColorSpan(Color.BLUE), 0,builder.length() , Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                logBuilder.append(builder);
                mTvLogMessage.setText(logBuilder);
            } else {
                int messageId = Integer.parseInt(mSetMessageId.getText().toString());
                String data = mSetData.getText().toString();
                String replaceData = data.replaceAll("[^-?0-9a-zA-Z]+", "");
                byte[] byteData = hexStringToByteArray(replaceData);

                Log.i(TAG, "Send message id : " + messageId + " data : " + byteArrayToHexString(byteData));
                builder.append("Send Vuc Message \t\t ID : " + messageId + " || Data : " + byteArrayToHexString(byteData) + "\n");
                builder.setSpan(new ForegroundColorSpan(Color.BLUE), 0,builder.length() , Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                logBuilder.append(builder);
                mTvLogMessage.setText(logBuilder);
                VucsTestJni.MessageManager_sendMessage(messageId, byteData);
            }
        });

        Button clearLog = view.findViewById(R.id.bClearLog);
        clearLog.setOnClickListener(v -> {
            Log.i(TAG, "Clear Log");
            logBuilder.clear();
            logBuilder.clearSpans();
            mTvLogMessage.setText(logBuilder);
        });

        return view;
    }

    private static byte[] hexStringToByteArray(String in) {
        int len = in.length();
        int byteSize = (len / 2) + (len % 2);
        byte[] out = new byte[byteSize];

        for (int i = 0; i < len; i += 2) {
            if(i + 1 >= len) {
                out[i / 2] = (byte) (Character.digit(in.charAt(i), 16) << 4);  //TODO : input 3 => 30 or 03 ?
            } else {
                out[i / 2] = (byte) ((Character.digit(in.charAt(i), 16) << 4)
                        + Character.digit(in.charAt(i + 1), 16));
            }
        }
        return out;
    }

    private static String byteArrayToHexString(byte[] bytes) {
        StringBuilder sb = new StringBuilder();

        for (byte b : bytes) {
            sb.append(String.format("%02X", b & 0xff)).append(" ");
        }
        return sb.toString();
    }
}
