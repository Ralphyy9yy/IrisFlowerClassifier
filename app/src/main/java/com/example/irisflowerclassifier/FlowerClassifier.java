package com.example.irisflowerclassifier;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.util.Log;

import org.tensorflow.lite.Interpreter;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class FlowerClassifier {
    private static final String TAG = "FlowerClassifier";
    private static final float CONFIDENCE_THRESHOLD = 0.60f; // Need reasonable confidence
    private Interpreter model;
    private List<String> labels;

    public FlowerClassifier(Context context) {
        initModel(context);
    }

    private void initModel(Context context) {
        try {
            InputStream is = context.getAssets().open("model_unquant.tflite");
            byte[] modelBytes = new byte[is.available()];
            is.read(modelBytes);
            is.close();

            ByteBuffer buffer = ByteBuffer.allocateDirect(modelBytes.length);
            buffer.order(ByteOrder.nativeOrder());
            buffer.put(modelBytes);
            buffer.rewind();

            model = new Interpreter(buffer);
            Log.d(TAG, "Model loded successfully");

            labels = new ArrayList<>();
            try (InputStream labelStream = context.getAssets().open("labels.txt");
                 Scanner scanner = new Scanner(labelStream)) {
                while (scanner.hasNextLine()) {
                    String line = scanner.nextLine().trim();
                    line = line.replaceAll("^\\d+\\s+", "");
                    if (!line.isEmpty()) {
                        labels.add(line);
                    }
                }
            }
            Log.d(TAG, "Labels loaded: " + labels);

        } catch (IOException e) {
            Log.e(TAG, "Failed to load model/labels", e);
        }
    }

    public String classify(Bitmap bitmap) {
        if (model == null || labels == null || labels.isEmpty() || bitmap == null) {
            return "Error: Model not loaded";
        }

        Bitmap resized = Bitmap.createScaledBitmap(bitmap, 224, 224, true);

        // ALWAYS check visual features FIRST before trusting the model
        boolean looksLikeFlower = hasFlowerLikeFeatures(resized);

        // Normalize to [0, 1]
        float[][][][] input = new float[1][224][224][3];
        for (int y = 0; y < 224; y++) {
            for (int x = 0; x < 224; x++) {
                int pixel = resized.getPixel(x, y);
                input[0][y][x][0] = Color.red(pixel) / 255f;
                input[0][y][x][1] = Color.green(pixel) / 255f;
                input[0][y][x][2] = Color.blue(pixel) / 255f;
            }
        }

        float[][] output = new float[1][labels.size()];
        model.run(input, output);

        // Find max confidence
        int maxIndex = 0;
        float maxConfidence = output[0][0];

        Log.d(TAG, "=== Predictions ===");
        for (int i = 0; i < output[0].length; i++) {
            Log.d(TAG, labels.get(i) + ": " + String.format("%.2f%%", output[0][i] * 100));
            if (output[0][i] > maxConfidence) {
                maxConfidence = output[0][i];
                maxIndex = i;
            }
        }

        // If visual check says it's NOT a flower, reject it regardless of model confidence
        if (!looksLikeFlower) {
            Log.d(TAG, "Rejected: Failed visual flower check");
            return "Non-Flower\nDoesn't have flower characteristics";
        }

        // Even if it looks like a flower, check if confidence is reasonable
        if (maxConfidence < CONFIDENCE_THRESHOLD) {
            return "Uncertain\nConfidence: " + String.format("%.1f%%", maxConfidence * 100);
        }

        // Return prediction
        String flowerName = labels.get(maxIndex);
        flowerName = flowerName.substring(0, 1).toUpperCase() + flowerName.substring(1);
        return flowerName + "\n" + String.format("%.1f%% confident", maxConfidence * 100);
    }

    /**
     * Enhanced flower detection - detects skin tones and rejects faces
     */
    private boolean hasFlowerLikeFeatures(Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();

        int sampleSize = 15;
        float totalSaturation = 0;
        float totalBrightness = 0;
        int pixelCount = 0;

        int skinTonePixels = 0; // Count skin-like pixels
        int colorfulPixels = 0;
        int grayPixels = 0;

        for (int x = 0; x < width; x += sampleSize) {
            for (int y = 0; y < height; y += sampleSize) {
                int pixel = bitmap.getPixel(x, y);
                int r = Color.red(pixel);
                int g = Color.green(pixel);
                int b = Color.blue(pixel);

                float[] hsv = new float[3];
                Color.RGBToHSV(r, g, b, hsv);
                totalSaturation += hsv[1];
                totalBrightness += hsv[2];

                // Detect skin tones (faces, hands, etc.)
                boolean isSkinTone = (r > 95 && g > 40 && b > 20 &&
                        r > g && r > b &&
                        Math.abs(r - g) > 15 &&
                        hsv[0] >= 0 && hsv[0] <= 50); // Hue range for skin

                if (isSkinTone) {
                    skinTonePixels++;
                }

                // Check if pixel is colorful (vibrant)
                if (hsv[1] > 0.3f && hsv[2] > 0.3f && hsv[2] < 0.95f) {
                    colorfulPixels++;
                }

                // Check if grayscale
                if (Math.abs(r - g) < 15 && Math.abs(r - b) < 15 && Math.abs(g - b) < 15) {
                    grayPixels++;
                }

                pixelCount++;
            }
        }

        if (pixelCount == 0) return false;

        float avgSaturation = totalSaturation / pixelCount;
        float avgBrightness = totalBrightness / pixelCount;
        float skinRatio = (float) skinTonePixels / pixelCount;
        float colorfulRatio = (float) colorfulPixels / pixelCount;
        float grayRatio = (float) grayPixels / pixelCount;

        Log.d(TAG, String.format("Visual check: sat=%.2f, bright=%.2f, skin=%.2f, colorful=%.2f, gray=%.2f",
                avgSaturation, avgBrightness, skinRatio, colorfulRatio, grayRatio));

        // Reject if too much skin tone (likely a face/person)
        if (skinRatio > 0.25f) {
            Log.d(TAG, "Rejected: Too much skin tone (likely a face)");
            return false;
        }

        // Reject if too grayscale
        if (grayRatio > 0.70f) {
            Log.d(TAG, "Rejected: Too grayscale");
            return false;
        }

        // Flowers need decent saturation and colorful pixels
        boolean hasSaturation = avgSaturation > 0.15f;
        boolean hasColorfulPixels = colorfulRatio > 0.12f;
        boolean hasGoodBrightness = avgBrightness > 0.25f && avgBrightness < 0.95f;

        boolean isFlower = hasSaturation && hasColorfulPixels && hasGoodBrightness;

        Log.d(TAG, "Visual result: " + (isFlower ? "LOOKS LIKE FLOWER" : "NOT A FLOWER"));

        return isFlower;
    }
}
