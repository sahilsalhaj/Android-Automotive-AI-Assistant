package com.renault.edge.reno;

import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class NumpyParser {

    private static final String TAG = "NumpyParser";

    public static float[][] parseFloat2D(byte[] npy) throws Exception {

        if (npy.length < 16) throw new Exception("NPY file too small");

        // ---- MAGIC CHECK ----
        if (!(npy[0] == (byte)0x93 && npy[1]=='N' && npy[2]=='U' && npy[3]=='M'
                && npy[4]=='P' && npy[5]=='Y')) {
            throw new Exception("Not a valid NPY file (magic mismatch)");
        }

        int major = npy[6] & 0xFF;
        int minor = npy[7] & 0xFF;

        int headerLen;
        if (major <= 1) {
            // v1.0 → 2-byte little-endian header length
            headerLen = (npy[8] & 0xFF) | ((npy[9] & 0xFF) << 8);
        } else {
            // v2.0/v3.0 → 4-byte little-endian header length
            headerLen = (npy[8] & 0xFF) |
                    ((npy[9] & 0xFF) << 8) |
                    ((npy[10] & 0xFF) << 16) |
                    ((npy[11] & 0xFF) << 24);
        }

        int headerStart = major <= 1 ? 10 : 12;
        int headerEnd = headerStart + headerLen;

        if (headerEnd > npy.length)
            throw new Exception("Header length exceeds file");

        String header = new String(npy, headerStart, headerLen, "UTF-8");

        // ---- Extract shape ----
        Pattern shapePattern = Pattern.compile("'shape'\\s*:\\s*\\(([^)]*)\\)");
        Matcher m = shapePattern.matcher(header);

        if (!m.find()) throw new Exception("Failed to parse shape from header");

        String shapeStr = m.group(1).trim();
        String[] dims = shapeStr.split(",");

        if (dims.length < 2) throw new Exception("Not a 2D array");

        int rows = Integer.parseInt(dims[0].trim());
        int cols = Integer.parseInt(dims[1].trim());

        // ---- dtype check ----
        if (!header.contains("'descr': '<f4'"))
            throw new Exception("This parser only supports float32 ('<f4')");

        // ---- Compute expected data start ----
        int dataOffset = headerEnd;

        // NPY spec requires 16-byte alignment
        int pad = dataOffset % 16;
        if (pad != 0) dataOffset += (16 - pad);

        int expectedBytes = rows * cols * 4;

        if (dataOffset + expectedBytes > npy.length)
            throw new Exception("Unexpected end-of-file in NPY data block");

        float[][] out = new float[rows][cols];

        ByteBuffer bb = ByteBuffer.wrap(npy, dataOffset, expectedBytes)
                .order(ByteOrder.LITTLE_ENDIAN);

        for (int i = 0; i < rows; i++) {
            bb.asFloatBuffer().get(out[i], 0, cols);
            bb.position(bb.position() + cols * 4);
        }

        Log.i(TAG, "NPY parsed OK: rows=" + rows + " cols=" + cols +
                " dataOffset=" + dataOffset + " headerLen=" + headerLen);

        return out;
    }
}
