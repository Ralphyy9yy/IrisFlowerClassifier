package com.example.irisflowerclassifier;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.io.IOException;

public class MainActivity extends AppCompatActivity {

    private static final int CAMERA_REQUEST_CODE = 1001;

    private FlowerClassifier classifier;
    private Button btnSelectImage;
    private Button btnTakePhoto;
    private ImageView previewImage;
    private TextView predictionText;
    private TextView tvHeader;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        btnSelectImage = findViewById(R.id.btnSelectImage);
        btnTakePhoto   = findViewById(R.id.btnTakePhoto);
        previewImage   = findViewById(R.id.previewImage);
        predictionText = findViewById(R.id.predictionText);
        tvHeader       = findViewById(R.id.tvHeader);

        classifier = new FlowerClassifier(this);

        // Pick from gallery
        btnSelectImage.setOnClickListener(v -> pickImage.launch("image/*"));

        // Take photo with camera (check permission first)
        btnTakePhoto.setOnClickListener(v -> {
            if (ContextCompat.checkSelfPermission(
                    this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                takePhoto.launch(null);
            } else {
                ActivityCompat.requestPermissions(
                        this,
                        new String[]{Manifest.permission.CAMERA},
                        CAMERA_REQUEST_CODE
                );
            }
        });
    }

    // Gallery picker
    private final ActivityResultLauncher<String> pickImage =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    try {
                        Bitmap bitmap = MediaStore.Images.Media
                                .getBitmap(getContentResolver(), uri);
                        handleBitmap(bitmap);
                    } catch (IOException e) {
                        e.printStackTrace();
                        Toast.makeText(this, "Failed to load image", Toast.LENGTH_SHORT).show();
                    }
                }
            });

    // Camera capture (returns a Bitmap preview)
    private final ActivityResultLauncher<Void> takePhoto =
            registerForActivityResult(new ActivityResultContracts.TakePicturePreview(), bitmap -> {
                if (bitmap != null) {
                    handleBitmap(bitmap);
                } else {
                    Toast.makeText(this, "Failed to capture photo", Toast.LENGTH_SHORT).show();
                }
            });

    // Common function to display & classify
    private void handleBitmap(Bitmap bitmap) {
        // Display image
        previewImage.setImageBitmap(bitmap);

        // Show "Analyzing..." message
        predictionText.setText("🔍 Analyzing...");

        // Classify in background thread to avoid UI freeze
        new Thread(() -> {
            String result = classifier.classify(bitmap);

            // Update UI on main thread
            runOnUiThread(() -> predictionText.setText(result));
        }).start();
    }

    // Handle runtime permission result
    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode == CAMERA_REQUEST_CODE) {
            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "Camera permission granted ✓", Toast.LENGTH_SHORT).show();
                // Launch camera immediately after permission granted
                takePhoto.launch(null);
            } else {
                Toast.makeText(this,
                        "Camera permission is required to take photos",
                        Toast.LENGTH_LONG).show();
            }
        }
    }
}
