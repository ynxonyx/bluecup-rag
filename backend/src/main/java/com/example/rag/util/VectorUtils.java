package com.example.rag.util;

public class VectorUtils {
    public static String toVectorLiteral(float[] v) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < v.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(Float.toString(v[i]));
        }
        sb.append("]");
        return sb.toString();
    }
}
