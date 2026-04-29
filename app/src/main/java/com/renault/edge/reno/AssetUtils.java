package com.renault.edge.reno;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;

public class AssetUtils {

    public static byte[] loadBytes(Context ctx, String filename) throws Exception {
        InputStream is = ctx.getAssets().open(filename);
        byte[] buffer = new byte[is.available()];
        is.read(buffer);
        is.close();
        return buffer;
    }
    public static String loadString(Context ctx, String filename) throws Exception {
        InputStream is = ctx.getAssets().open(filename);
        BufferedReader br = new BufferedReader(new InputStreamReader(is));
        StringBuilder sb = new StringBuilder();
        String line;

        while ((line = br.readLine()) != null) {
            sb.append(line).append("\n");
        }

        br.close();
        return sb.toString();
    }
}
