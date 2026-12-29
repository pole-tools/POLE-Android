/*
 * Copyright (C) 2027 東京西部くらしの移動会議
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 *
 * See the LICENSE file for details.
 */

package org.pole.survey;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.ClipData;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.widget.ImageView;
import android.os.Build;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedWriter;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

import android.content.res.ColorStateList;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;


public class MainActivity extends Activity {

    private class ZoomTouchListener implements View.OnTouchListener {
        private final ImageView imageView;
        private final ScaleGestureDetector scaleDetector;
        private float scale = 1.0f;
        private float lastX;
        private float lastY;
        private float translateX = 0.0f;
        private float translateY = 0.0f;
        private boolean dragging = false;

        ZoomTouchListener(ImageView imageView) {
            this.imageView = imageView;
            this.scaleDetector = new ScaleGestureDetector(
                MainActivity.this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        scale = Math.max(1.0f, Math.min(
                            10.0f, scale * detector.getScaleFactor()));
                        if (scale == 1.0f) {
                            translateX = 0.0f;
                            translateY = 0.0f;
                        }
                        applyTransform();
                        return true;
                    }
                });
        }

        private void applyTransform() {
            imageView.setScaleX(scale);
            imageView.setScaleY(scale);
            imageView.setTranslationX(translateX);
            imageView.setTranslationY(translateY);
        }

        void reset() {
            scale = 1.0f;
            translateX = 0.0f;
            translateY = 0.0f;
            applyTransform();
        }

        @Override
        public boolean onTouch(View view, MotionEvent event) {
            scaleDetector.onTouchEvent(event);

            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastX = event.getX();
                    lastY = event.getY();
                    dragging = true;
                    break;

                case MotionEvent.ACTION_MOVE:
                    if (dragging && scale > 1.0f
                            && event.getPointerCount() == 1
                            && !scaleDetector.isInProgress()) {
                        translateX += event.getX() - lastX;
                        translateY += event.getY() - lastY;
                        applyTransform();
                    }
                    lastX = event.getX();
                    lastY = event.getY();
                    break;

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    break;
            }
            return true;
        }
    }

    private static final int REQUEST_LOCATION = 100;
    private static final int REQUEST_CAMERA = 200;
    private static final int REQUEST_EXPORT = 300;
    private static final String PREFS_NAME = "pole_settings";
    private static final String KEY_EMAIL = "destination_email";

    private void saveDestinationEmail(String email) {
    SharedPreferences prefs =
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE);

    prefs.edit()
        .putString(KEY_EMAIL, email)
        .apply();
    }
    private String getDestinationEmail() {
    SharedPreferences prefs =
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
    return prefs.getString(KEY_EMAIL, "");
    }

    private TextView clockView;
    private TextView statusView;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private LocationManager locationManager;
    private LocationListener locationListener;
    private Runnable locationTimeout;

    private Location pendingLocation;
    private Uri pendingPhotoUri;
    private long pendingCaptureTime;
    private boolean waitingForLocation = false;

    private final Runnable clockRunnable = new Runnable() {
        @Override
        public void run() {
            if (clockView != null) {
                clockView.setText(now());
            }
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        locationManager =
            (LocationManager) getSystemService(LOCATION_SERVICE);

        showHomeScreen();
        handler.post(clockRunnable);
    }

        private void showEmailSettingsScreen() {
        LinearLayout layout = newScreenLayout();

        TextView title = new TextView(this);
        title.setText("メール設定");
        title.setTextSize(24);
        title.setGravity(Gravity.CENTER);
        layout.addView(title);

        TextView description = new TextView(this);
        description.setText(
            "調査写真の送信先メールアドレスを設定します。"
        );
        description.setTextSize(16);

        LinearLayout.LayoutParams descriptionParams =
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            );
        descriptionParams.setMargins(0, 24, 0, 12);
        layout.addView(description, descriptionParams);

        EditText emailInput = new EditText(this);
        emailInput.setHint("メールアドレス");
        emailInput.setInputType(
            android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        );
        emailInput.setSingleLine(true);
        emailInput.setText(getDestinationEmail());

        layout.addView(emailInput);

        addModeButton(layout, "保存", () -> {
            String email = emailInput.getText().toString().trim();

            if (!android.util.Patterns.EMAIL_ADDRESS
                    .matcher(email).matches()) {
                showMessage("メールアドレスを正しく入力してください");
                return;
            }

            saveDestinationEmail(email);
            showMessage("メールアドレスを保存しました");
            showHomeScreen();
        });

        addModeButton(
            layout, "キャンセル", this::showHomeScreen
        );

        setContentView(layout);
    }

    private LinearLayout newScreenLayout(){
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER_HORIZONTAL);
        layout.setPadding(24, 32, 24, 32);
        return layout;
    }

    private Button addModeButton(
            LinearLayout layout, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(18);
        button.setMinHeight(64);
        button.setAllCaps(false);

        LinearLayout.LayoutParams params =
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            );
        params.setMargins(0, 12, 0, 0);
        layout.addView(button, params);

        button.setOnClickListener(v -> action.run());

        return button;
    }

     private void setButtonColor(Button button, int color) {
        button.setBackgroundTintList(
            ColorStateList.valueOf(color));
        button.setTextColor(Color.WHITE);
    }

     private Button addCircleButton(
            LinearLayout layout,
            String label,
            int color,
            Runnable action) {

        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(20);
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);

        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(color);
        button.setBackground(shape);

        int size = (int) (112 * getResources()
                .getDisplayMetrics().density);

        LinearLayout.LayoutParams params =
            new LinearLayout.LayoutParams(size, size);
        params.setMargins(12, 24, 12, 24);

        layout.addView(button, params);
        button.setOnClickListener(v -> action.run());

        return button;
    }

    private void showHomeScreen() {
        LinearLayout layout = newScreenLayout();

        TextView title = new TextView(this);
        title.setText("POLE現場調査システム");
        title.setTextSize(24);

        title.setGravity(Gravity.CENTER);
        layout.addView(title);

        clockView = new TextView(this);
        clockView.setTextSize(20);
        clockView.setGravity(Gravity.CENTER);

        LinearLayout.LayoutParams clockParams =
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            );
        clockParams.setMargins(0, 24, 0, 24);
        layout.addView(clockView, clockParams);

        LinearLayout buttonRow = new LinearLayout(this);
        buttonRow.setOrientation(LinearLayout.HORIZONTAL);
        buttonRow.setGravity(Gravity.CENTER);

        addCircleButton(
            buttonRow,
            "撮影",
            Color.parseColor("#2E7D32"),
            this::showCaptureScreen
        );

        addCircleButton(
            buttonRow,
            "記録",
            Color.parseColor("#1565C0"),
            this::showRecordScreen
        );

        LinearLayout.LayoutParams rowParams =
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            );
        rowParams.setMargins(0, 32, 0, 0);
        layout.addView(buttonRow, rowParams);

        addModeButton(
            layout,
            "メール設定",
            this::showEmailSettingsScreen
        );

        setContentView(layout);
    }

    private void showCaptureScreen() {
        LinearLayout layout = newScreenLayout();
	layout.setBackgroundColor(Color.parseColor("#EAF4EC"));

        TextView title = new TextView(this);
        title.setText("撮影モード");
        title.setTextSize(24);
	title.setTextColor(Color.parseColor("#2E7D32"));
        title.setGravity(Gravity.CENTER);
        layout.addView(title);

        clockView = new TextView(this);
        clockView.setTextSize(20);
        clockView.setGravity(Gravity.CENTER);

        LinearLayout.LayoutParams clockParams =
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            );
        clockParams.setMargins(0, 24, 0, 24);
        layout.addView(clockView, clockParams);

        Button photoButton = new Button(this);
        photoButton.setText("写真を撮影（GPS測位）");
	setButtonColor(photoButton, Color.parseColor("#2E7D32"));

        LinearLayout.LayoutParams photoParams =
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            );
        photoParams.setMargins(0, 16, 0, 0);
        layout.addView(photoButton, photoParams);
        photoButton.setOnClickListener(v -> beginLocationCapture());

        statusView = new TextView(this);
        statusView.setText(
            "写真は Pictures/POLE に保存されます。\n" +
            "位置情報は写真のEXIFと調査記録に保存します。"
        );
        statusView.setTextSize(16);

        LinearLayout.LayoutParams statusParams =
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            );
        statusParams.setMargins(0, 24, 0, 0);
        layout.addView(statusView, statusParams);

        addModeButton(layout, "メイン画面に戻る", this::showHomeScreen);

        setContentView(layout);
    }


    private void showRecordScreen() {
        LinearLayout layout = newScreenLayout();
	layout.setBackgroundColor(Color.parseColor("#EAF2FA"));
        TextView title = new TextView(this);
        title.setText("記録モード");
        title.setTextSize(24);
	title.setTextColor(Color.parseColor("#1565C0"));
        title.setGravity(Gravity.CENTER);
        layout.addView(title);

        TextView description = new TextView(this);
        description.setText("写真を選択して観察メモを追加します。");
        description.setTextSize(16);
        layout.addView(description);

	ScrollView scrollView = new ScrollView(this);
	scrollView.setBackgroundColor(Color.parseColor("#EAF2FA"));

	LinearLayout photoList = new LinearLayout(this);
	photoList.setOrientation(LinearLayout.VERTICAL);
	photoList.setBackgroundColor(Color.parseColor("#EAF2FA"));



        scrollView.addView(photoList);

        ArrayList<String> filenames = new ArrayList<>();
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<Uri> photoUris = new ArrayList<>();

        String[] projection = {
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATE_ADDED
        };

        String selection;
        String[] selectionArgs;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            selection = MediaStore.Images.Media.RELATIVE_PATH + "=?";
            selectionArgs = new String[] {"Pictures/POLE/"};
        } else {
            selection = MediaStore.Images.Media.DISPLAY_NAME + " LIKE ?";
            selectionArgs = new String[] {"POLE_%"};
        }

        try (Cursor cursor = getContentResolver().query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection, selection, selectionArgs,
                MediaStore.Images.Media.DATE_ADDED + " DESC")) {

            if (cursor == null) {
                showMessage("写真一覧を取得できませんでした");
                return;
            }

            int idIndex = cursor.getColumnIndex(
                MediaStore.Images.Media._ID);
            int nameIndex = cursor.getColumnIndex(
                MediaStore.Images.Media.DISPLAY_NAME);
            int dateIndex = cursor.getColumnIndex(
                MediaStore.Images.Media.DATE_ADDED);

            if (idIndex < 0 || nameIndex < 0 || dateIndex < 0) {
                showMessage("写真情報の形式を確認できません");
                return;
            }

            SimpleDateFormat dateFormat = new SimpleDateFormat(
                "yyyy-MM-dd HH:mm:ss", Locale.US);

            while (cursor.moveToNext()) {
                long imageId = cursor.getLong(idIndex);
                String filename = cursor.getString(nameIndex);
                long dateAdded = cursor.getLong(dateIndex);

                if (filename == null) {
                    continue;
                }

                Uri photoUri = ContentUris.withAppendedId(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    imageId);

                filenames.add(filename);
                photoUris.add(photoUri);
                labels.add(filename + "\n" +
                    dateFormat.format(new Date(dateAdded * 1000L)));
            }

        } catch (Exception e) {
            showMessage("写真一覧の取得に失敗しました");
            return;
        }

        if (filenames.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Pictures/POLE に写真がありません。");
            empty.setTextSize(16);
            photoList.addView(empty);

	} else {
            java.util.HashMap<String, String> memos =
                loadAllMemos();

            java.util.HashSet<String> sentPhotos =
                loadAllSentPhotos();


            int[] displayedCount = {
                Math.min(20, filenames.size())
            };

            addPhotoRows(
                photoList, filenames, labels, photoUris,
                memos, sentPhotos, 0, displayedCount[0]);

            if (displayedCount[0] < filenames.size()) {
                Button moreButton = new Button(this);
                moreButton.setText("さらに過去の写真を表示");

                moreButton.setOnClickListener(v -> {
                    int start = displayedCount[0];
                    int end = Math.min(
                        start + 20, filenames.size());

                    photoList.removeView(moreButton);

                    addPhotoRows(
                        photoList, filenames, labels, photoUris,
                        memos, sentPhotos, start, end);

                    displayedCount[0] = end;

                    if (end < filenames.size()) {
                        photoList.addView(moreButton);
                    }
                });

                photoList.addView(moreButton);
            }
	}


        LinearLayout.LayoutParams listParams =
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        layout.addView(scrollView, listParams);

        addModeButton(layout, "写真一覧を更新", this::showRecordScreen);
	addModeButton(layout, "調査記録を書き出す", this::exportRecords);
        addModeButton(layout, "メイン画面に戻る", this::showHomeScreen);

        setContentView(layout);
    }


    private void addPhotoRows(
            LinearLayout photoList,
            ArrayList<String> filenames,
            ArrayList<String> labels,
            ArrayList<Uri> photoUris,
            java.util.HashMap<String, String> memos,
            java.util.HashSet<String> sentPhotos,
            int start, int end) {

        for (int i = start; i < end; i++) {
            final String filename = filenames.get(i);
            final Uri photoUri = photoUris.get(i);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(4, 8, 4, 8);

            ImageView thumbnail = new ImageView(this);
            thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);

            int thumbWidth = dp(120);
            int thumbHeight = dp(110);

            row.addView(thumbnail, new LinearLayout.LayoutParams(
                thumbWidth, thumbHeight));

            setScaledImage(
                thumbnail, photoUri, thumbWidth, thumbHeight);

            TextView info = new TextView(this);

            String memoStatus =
                memos.getOrDefault(filename, "").isEmpty()
                ? "未記録"
                : "✓ メモ記録済み";

            String mailStatus = sentPhotos.contains(filename)
                ? "✓ メール送信済み"
                : "未送信";

            info.setText(
                labels.get(i) + "\n"
                + memoStatus + "\n"
                + mailStatus
            );

            info.setTextSize(13);
            info.setPadding(dp(10), 0, 0, 0);

            LinearLayout.LayoutParams infoParams =
                new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);

            row.addView(info, infoParams);

            row.setOnClickListener(
                v -> showPhotoMemoScreen(filename, photoUri));

            photoList.addView(row);
        }
    }

    private int dp(int value) {
        return Math.round(
            value * getResources().getDisplayMetrics().density);
    }

    private void setScaledImage(
            ImageView imageView, Uri photoUri,
            int targetWidth, int targetHeight) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;

            try (java.io.InputStream stream =
                    getContentResolver().openInputStream(photoUri)) {
                if (stream == null) {
                    throw new IOException("写真を開けません");
                }
                BitmapFactory.decodeStream(stream, null, bounds);
            }

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw new IOException("写真のサイズを取得できません");
            }

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = 1;

            while (bounds.outWidth / (options.inSampleSize * 2)
                        >= targetWidth
                    && bounds.outHeight / (options.inSampleSize * 2)
                        >= targetHeight) {
                options.inSampleSize *= 2;
            }

            try (java.io.InputStream stream =
                    getContentResolver().openInputStream(photoUri)) {
                if (stream == null) {
                    throw new IOException("写真を開けません");
                }
                Bitmap bitmap = BitmapFactory.decodeStream(
                    stream, null, options);
                if (bitmap == null) {
                    throw new IOException("写真を読み込めません");
                }
                imageView.setImageBitmap(bitmap);
            }
        } catch (Exception e) {
            imageView.setImageDrawable(null);
        }
    }

    private void showPhotoMemoScreen(String filename, Uri photoUri) {
        ScrollView scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);

        LinearLayout layout = newScreenLayout();
        scrollView.addView(layout);

        TextView title = new TextView(this);
        title.setText("観察メモ");
        title.setTextSize(22);
        title.setGravity(Gravity.CENTER);
        layout.addView(title);

        TextView fileLabel = new TextView(this);
        fileLabel.setText(filename);
        fileLabel.setTextSize(12);
        layout.addView(fileLabel);

        ImageView photo = new ImageView(this);
        photo.setScaleType(ImageView.ScaleType.FIT_CENTER);

        int screenWidth =
            getResources().getDisplayMetrics().widthPixels;

        int photoHeight = dp(260);
        LinearLayout.LayoutParams photoParams =
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                photoHeight);
        photoParams.setMargins(0, dp(8), 0, dp(8));
        layout.addView(photo, photoParams);

        setScaledImage(photo, photoUri, screenWidth, photoHeight);

        ZoomTouchListener zoomTouchListener = new ZoomTouchListener(photo);
        photo.setOnTouchListener(zoomTouchListener);

        Button resetZoomButton = new Button(this);
        resetZoomButton.setText("写真の拡大をリセット");
        resetZoomButton.setOnClickListener(
            v -> zoomTouchListener.reset());
        layout.addView(resetZoomButton);

        TextView memoLabel = new TextView(this);
        memoLabel.setText("この写真について気づいたこと");
        memoLabel.setTextSize(15);
        layout.addView(memoLabel);

        EditText input = new EditText(this);
        input.setHint("観察メモを入力・修正できます");
        input.setMinLines(3);
        input.setMaxLines(6);
        input.setVerticalScrollBarEnabled(true);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setText(loadLatestMemo(filename));
        input.setOnTouchListener((v, event) -> {
            v.getParent().requestDisallowInterceptTouchEvent(true);

            if (event.getAction()
                    == android.view.MotionEvent.ACTION_UP) {
                v.getParent().requestDisallowInterceptTouchEvent(false);
            }

            return false;
        });
        layout.addView(input, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT));

        input.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                scrollView.post(() ->
                    scrollView.smoothScrollTo(0, input.getTop()));
            }
        });

        Button saveButton = new Button(this);
        saveButton.setText("メモを保存");
        saveButton.setOnClickListener(v -> {
            String memo = input.getText().toString().trim();

            if (memo.isEmpty()) {
                showMessage("メモが空です。保存しませんでした");
                return;
            }

            memo = memo.replace('\t', ' ')
                       .replace('\r', ' ')
                       .replace('\n', ' ');

            appendMemo(filename, memo);
            showRecordScreen();
        });
        layout.addView(saveButton);

        Button sendButton = new Button(this);
        sendButton.setText("メモを保存してメール送信");
        sendButton.setOnClickListener(v -> {
            String memo = input.getText().toString().trim();

            if (memo.isEmpty()) {
                showMessage("メモが空です。保存しませんでした");
                return;
            }

            memo = memo.replace('\t', ' ')
                       .replace('\r', ' ')
                       .replace('\n', ' ');

            appendMemo(filename, memo);
            sendPhotoByEmail(filename, photoUri, memo);
        });
        layout.addView(sendButton);

        Button sentButton = new Button(this);
        sentButton.setText("メール送信済みにする");
        setButtonColor(sentButton, Color.parseColor("#EF6C00"));
        sentButton.setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                .setTitle("メール送信の確認")
                .setMessage("この写真のメールを実際に送信しましたか？")
                .setPositiveButton("送信済みにする", (dialog, which) -> {
			if(saveMailStatus(filename)){
                    showMessage("メール送信済みとして記録しました");
                    showRecordScreen();
			}
                })
                .setNegativeButton("キャンセル", null)
                .show();
        });
        layout.addView(sentButton);

        addModeButton(
            layout, "保存せず写真一覧に戻る", this::showRecordScreen);

        setContentView(scrollView);
    }

    private void sendPhotoByEmail(
            String filename, Uri photoUri, String memo) {

        String recordLine = null;

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(
                    openFileInput("pole_records.tsv"),
                    StandardCharsets.UTF_8))) {

            String line;
            while ((line = reader.readLine()) != null) {
                String[] fields = line.split("\\t", -1);

                if (fields.length >= 9
                        && "PHOTO".equals(fields[1])
                        && photoUri.toString().equals(fields[2])) {
                    recordLine = line;
                }
            }
        } catch (IOException e) {
            showMessage("位置情報の記録を読み込めませんでした");
            return;
        }

        StringBuilder body = new StringBuilder();
        body.append("POLE現場調査\n");
        body.append("写真ファイル名: ").append(filename).append('\n');
        body.append("観察メモ: ").append(memo).append('\n');

        if (recordLine != null) {
            String[] fields = recordLine.split("\\t", -1);
            body.append("緯度: ").append(fields[3]).append('\n');
            body.append("経度: ").append(fields[4]).append('\n');
            body.append("測位精度(m): ").append(fields[5]).append('\n');
            body.append("EXIF書き込み結果: ").append(fields[6]).append('\n');
            body.append("GPS測位時刻: ").append(fields[7]).append('\n');
            body.append("撮影開始時刻: ").append(fields[8]).append('\n');
        } else {
            body.append("位置情報: 対応する撮影記録が見つかりません\n");
        }

        String destinationEmail = getDestinationEmail();

        if (destinationEmail.isEmpty()) {
            showMessage("送信先メールアドレスを設定してください");
            showEmailSettingsScreen();
            return;
        }

        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("image/jpeg");
        intent.putExtra(
            Intent.EXTRA_EMAIL,
            new String[] {destinationEmail});

        intent.putExtra(
            Intent.EXTRA_SUBJECT, "POLE現場調査: " + filename);
        intent.putExtra(Intent.EXTRA_TEXT, body.toString());
        intent.putExtra(Intent.EXTRA_STREAM, photoUri);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(
            ClipData.newUri(getContentResolver(), "POLE写真", photoUri));

        try {
            startActivity(Intent.createChooser(intent, "メールアプリを選択"));
        } catch (Exception e) {
            showMessage("メールアプリを開けませんでした");
        }
    }

    private boolean saveMailStatus(String filename) {
        String timestamp = new SimpleDateFormat(
            "yyyy-MM-dd HH:mm:ss", Locale.JAPAN)
            .format(new Date());

        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(
                    openFileOutput(
                        "pole_mail_status.tsv",
                        MODE_APPEND),
                    StandardCharsets.UTF_8))) {

            writer.write(filename + "\t" + timestamp);
            writer.newLine();
	    return true;


        } catch (IOException e) {
            showMessage("メール送信状態を保存できませんでした");
	    return false;
        }
    }

    private java.util.HashSet<String> loadAllSentPhotos() {
        java.util.HashSet<String> sentPhotos =
            new java.util.HashSet<>();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(
                    openFileInput("pole_mail_status.tsv"),
                    StandardCharsets.UTF_8))) {

            String line;
            while ((line = reader.readLine()) != null) {
                String[] fields = line.split("\\t", -1);

                if (fields.length >= 2) {
                    sentPhotos.add(fields[0]);
                }
            }

        } catch (IOException e) {
            // ファイルがない場合は空の一覧として扱う
        }

        return sentPhotos;
    }


    private boolean isPhotoSent(String filename) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(
                    openFileInput("pole_mail_status.tsv"),
                    StandardCharsets.UTF_8))) {

            String line;
            while ((line = reader.readLine()) != null) {
                String[] fields = line.split("\\t", -1);

                if (fields.length >= 2
                        && filename.equals(fields[0])) {
                    return true;
                }
            }

        } catch (IOException e) {
            // ファイルがない場合は未送信として扱う
        }

        return false;
    }

    private java.util.HashMap<String, String> loadAllMemos() {
    java.util.HashMap<String, String> memos =
        new java.util.HashMap<>();

    try (BufferedReader reader = new BufferedReader(
            new InputStreamReader(
                openFileInput("pole_memos.tsv"),
                StandardCharsets.UTF_8))) {

        String line;
        while ((line = reader.readLine()) != null) {
            String[] fields = line.split("\t", 3);

            if (fields.length < 3
                    || fields[0].equals("recorded_at")) {
                continue;
            }

            memos.put(fields[1], fields[2]);
        }

    } catch (IOException e) {
        // ファイルがない場合は空の一覧として扱う
    }

    return memos;
}

    private String loadLatestMemo(String filename) {
        java.io.File memoFile = getFileStreamPath("pole_memos.tsv");
        if (!memoFile.exists() || memoFile.length() == 0) {
            return "";
        }

        String latestMemo = "";

        try (java.io.BufferedReader reader =
                new java.io.BufferedReader(
                    new java.io.InputStreamReader(
                        openFileInput("pole_memos.tsv"),
                        StandardCharsets.UTF_8))) {

            String line;
            while ((line = reader.readLine()) != null) {
                String[] fields = line.split("\t", 3);

                if (fields.length < 3
                        || fields[0].equals("recorded_at")) {
                    continue;
                }

                if (fields[1].equals(filename)) {
                    latestMemo = fields[2];
                }
            }
        } catch (IOException e) {
            showMessage("保存済みメモを読み込めませんでした");
        }

        return latestMemo;
    }

    private void appendMemo(String filename, String memo) {
        java.io.File memoFile = getFileStreamPath("pole_memos.tsv");
        boolean writeHeader =
            !memoFile.exists() || memoFile.length() == 0;

        try (
            FileOutputStream fos =
                openFileOutput("pole_memos.tsv", MODE_APPEND);
            OutputStreamWriter osw =
                new OutputStreamWriter(fos, StandardCharsets.UTF_8);
            BufferedWriter writer = new BufferedWriter(osw)
        ) {
            if (writeHeader) {
                writer.write("recorded_at\tphoto_filename\tmemo");
                writer.newLine();
            }

            writer.write(now());
            writer.write('\t');
            writer.write(filename);
            writer.write('\t');
            writer.write(memo);
            writer.newLine();

            showMessage("観察メモを保存しました");

        } catch (IOException e) {
            showMessage("観察メモの保存に失敗しました");
        }
    }

    private void beginLocationCapture() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                new String[] {
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                },
                REQUEST_LOCATION
            );
            return;
        }

        startLocationCapture();
    }

    private void startLocationCapture() {
        if (waitingForLocation) {
            showMessage("位置情報を取得中です。お待ちください");
            return;
        }

        if (!locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            showMessage(
                "端末の位置情報設定を確認してください"
            );
            return;
        }

        waitingForLocation = true;
        pendingLocation = null;

        statusView.setText(
            "衛星測位中です。\n" +
            "屋外で空が開けた場所に立ち、しばらくお待ちください。"
        );

        locationListener = new LocationListener() {
            @Override
            public void onLocationChanged(Location location) {
                if (!waitingForLocation || location == null) {
                    return;
                }

                pendingLocation = new Location(location);
                stopLocationUpdates();

                statusView.setText(
                    String.format(
                        Locale.US,
                        "測位成功\n緯度: %.7f\n経度: %.7f\n精度: %.1f m\nカメラを起動します。",
                        location.getLatitude(),
                        location.getLongitude(),
                        location.hasAccuracy()
                            ? location.getAccuracy() : -1.0
                    )
                );

                launchCamera();
            }

            @Override
            public void onProviderEnabled(String provider) {
            }

            @Override
            public void onProviderDisabled(String provider) {
            }

            @Override
            public void onStatusChanged(
                    String provider, int status, Bundle extras) {
            }
        };

        locationTimeout = () -> {
            if (waitingForLocation) {
                stopLocationUpdates();
                statusView.setText(
                    "測位できませんでした。\n" +
                    "屋外で再試行してください。"
                );
                showMessage("測位タイムアウト（30秒）");
            }
        };

        try {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                1000L,
                0f,
                locationListener,
                Looper.getMainLooper()
            );
            handler.postDelayed(locationTimeout, 30000L);

        } catch (SecurityException e) {
            stopLocationUpdates();
            showMessage("位置情報の権限がありません");
        } catch (Exception e) {
            stopLocationUpdates();
            showMessage("測位を開始できませんでした");
        }
    }

    private void stopLocationUpdates() {
        waitingForLocation = false;

        if (locationTimeout != null) {
            handler.removeCallbacks(locationTimeout);
            locationTimeout = null;
        }

        if (locationManager != null && locationListener != null) {
            try {
                locationManager.removeUpdates(locationListener);
            } catch (SecurityException ignored) {
            }
            locationListener = null;
        }
    }

    private void launchCamera() {
        String filename = "POLE_" +
            new SimpleDateFormat(
                "yyyyMMdd_HHmmss", Locale.US
            ).format(new Date()) + ".jpg";

        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, filename);
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        values.put(
            MediaStore.Images.Media.RELATIVE_PATH,
            "Pictures/POLE"
        );

        try {
            pendingPhotoUri = getContentResolver().insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values
            );

            if (pendingPhotoUri == null) {
                showMessage("写真の保存先を作成できませんでした");
                return;
            }

            Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            intent.putExtra(MediaStore.EXTRA_OUTPUT, pendingPhotoUri);
            intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            if (intent.resolveActivity(getPackageManager()) != null) {
                pendingCaptureTime = System.currentTimeMillis();
                startActivityForResult(intent, REQUEST_CAMERA);
            } else {
                getContentResolver().delete(pendingPhotoUri, null, null);
                pendingPhotoUri = null;
                showMessage("カメラアプリが見つかりません");
            }

        } catch (Exception e) {
            if (pendingPhotoUri != null) {
                getContentResolver().delete(pendingPhotoUri, null, null);
                pendingPhotoUri = null;
            }
            showMessage("カメラを起動できませんでした");
        }
    }

    private boolean writeExif(Uri uri, Location location)
            throws IOException {

        if (android.os.Build.VERSION.SDK_INT < 24) {
            throw new IOException("このAndroidではEXIF編集に対応していません");
        }

        try (ParcelFileDescriptor pfd =
                 getContentResolver().openFileDescriptor(uri, "rw")) {

            if (pfd == null) {
                throw new IOException("写真ファイルを開けません");
            }

            ExifInterface exif =
                new ExifInterface(pfd.getFileDescriptor());

            // カメラが記録した撮影日時があれば維持する。
            // 記録がなければ、カメラ起動時刻を補完する。
            String dateTime = exif.getAttribute(
                ExifInterface.TAG_DATETIME_ORIGINAL
            );

            if (dateTime == null || dateTime.isEmpty()) {
                dateTime = new SimpleDateFormat(
                    "yyyy:MM:dd HH:mm:ss", Locale.US
                ).format(new Date(pendingCaptureTime));

                exif.setAttribute(
                    ExifInterface.TAG_DATETIME_ORIGINAL, dateTime
                );
                exif.setAttribute(
                    ExifInterface.TAG_DATETIME, dateTime
                );
            }

            double latitude = location.getLatitude();
            double longitude = location.getLongitude();

            exif.setAttribute(
                ExifInterface.TAG_GPS_LATITUDE,
                toDmsRational(latitude)
            );
            exif.setAttribute(
                ExifInterface.TAG_GPS_LATITUDE_REF,
                latitude < 0 ? "S" : "N"
            );
            exif.setAttribute(
                ExifInterface.TAG_GPS_LONGITUDE,
                toDmsRational(longitude)
            );
            exif.setAttribute(
                ExifInterface.TAG_GPS_LONGITUDE_REF,
                longitude < 0 ? "W" : "E"
            );

            // 測位時刻はUTCでGPS日時タグに記録する。
            Date gpsDate = new Date(location.getTime());
            SimpleDateFormat gpsDateFormat =
                new SimpleDateFormat("yyyy:MM:dd", Locale.US);
            gpsDateFormat.setTimeZone(TimeZone.getTimeZone("UTC"));

            SimpleDateFormat gpsTimeFormat =
                new SimpleDateFormat("HH:mm:ss", Locale.US);
            gpsTimeFormat.setTimeZone(TimeZone.getTimeZone("UTC"));

            String[] hms = gpsTimeFormat.format(gpsDate).split(":");
            exif.setAttribute(
                ExifInterface.TAG_GPS_DATESTAMP,
                gpsDateFormat.format(gpsDate)
            );
            exif.setAttribute(
                ExifInterface.TAG_GPS_TIMESTAMP,
                Integer.parseInt(hms[0]) + "/1," +
                Integer.parseInt(hms[1]) + "/1," +
                Integer.parseInt(hms[2]) + "/1"
            );

            if (location.hasAltitude()) {
                double altitude = location.getAltitude();
                exif.setAttribute(
                    ExifInterface.TAG_GPS_ALTITUDE,
                    Math.round(Math.abs(altitude) * 1000) + "/1000"
                );
                exif.setAttribute(
                    ExifInterface.TAG_GPS_ALTITUDE_REF,
                    altitude < 0 ? "1" : "0"
                );
            }

            exif.saveAttributes();
            return true;
        }
    }

    private String toDmsRational(double coordinate) {
        double value = Math.abs(coordinate);

        int degrees = (int) value;
        double minutesValue = (value - degrees) * 60.0;
        int minutes = (int) minutesValue;
        int secondsMilli = (int) Math.round(
            (minutesValue - minutes) * 60.0 * 1000.0
        );

        if (secondsMilli >= 60000) {
            secondsMilli = 0;
            minutes++;
        }
        if (minutes >= 60) {
            minutes = 0;
            degrees++;
        }

        return degrees + "/1," + minutes + "/1," +
            secondsMilli + "/1000";
    }

    @Override
    protected void onActivityResult(
            int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQUEST_EXPORT) {
            if (resultCode == RESULT_OK && data != null) {
                Uri destination = data.getData();
                if (destination != null) {
                    writeExport(destination);
                }
            }
            return;
        }

        if (requestCode != REQUEST_CAMERA) {
            return;
        }

        if (resultCode == Activity.RESULT_OK
                && pendingPhotoUri != null
                && pendingLocation != null) {

            Location loc = pendingLocation;
            boolean exifSaved = false;
            String exifError = "";

            try {
                exifSaved = writeExif(pendingPhotoUri, loc);
            } catch (Exception e) {
                exifError = e.getMessage() == null
                    ? e.getClass().getSimpleName() : e.getMessage();
            }

            String accuracy = loc.hasAccuracy()
                ? String.format(Locale.US, "%.1f", loc.getAccuracy())
                : "";

            String record = String.format(
                Locale.US,
                "%s\tPHOTO\t%s\t%.7f\t%.7f\t%s\t%s\t%s\t%s",
                now(),
                pendingPhotoUri.toString(),
                loc.getLatitude(),
                loc.getLongitude(),
                accuracy,
                exifSaved ? "EXIF_OK" : "EXIF_FAILED",
                new SimpleDateFormat(
                    "yyyy-MM-dd HH:mm:ss", Locale.US
                ).format(new Date(loc.getTime())),
                new SimpleDateFormat(
                    "yyyy-MM-dd HH:mm:ss", Locale.US
                ).format(new Date(pendingCaptureTime))
            );

            appendRecord(record);

            if (exifSaved) {
                statusView.setText(
                    String.format(
                        Locale.US,
                        "写真と位置情報を記録しました。\n" +
                        "EXIF GPS: 書き込み成功\n" +
                        "緯度: %.7f\n経度: %.7f\n精度: %.1f m\n" +
                        "写真: Pictures/POLE",
                        loc.getLatitude(),
                        loc.getLongitude(),
                        loc.hasAccuracy() ? loc.getAccuracy() : -1.0
                    )
                );
                showMessage("写真とEXIF位置情報を記録しました");
            } else {
                statusView.setText(
                    "写真と調査記録は保存しましたが、\n" +
                    "写真のEXIF書き込みに失敗しました。\n" +
                    "記録は残っています。"
                );
                showMessage("EXIF書き込み失敗: " + exifError);
            }

        } else {
            if (pendingPhotoUri != null) {
                getContentResolver().delete(pendingPhotoUri, null, null);
            }
            showMessage("撮影はキャンセルされました");
        }

        pendingPhotoUri = null;
        pendingLocation = null;
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults) {
        super.onRequestPermissionsResult(
            requestCode, permissions, grantResults
        );

        if (requestCode == REQUEST_LOCATION) {
            if (checkSelfPermission(
                    Manifest.permission.ACCESS_FINE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED) {
                startLocationCapture();
            } else {
                showMessage(
                    "正確な位置情報を許可してください"
                );
            }
        }
    }

    private String now() {
        return new SimpleDateFormat(
            "yyyy-MM-dd HH:mm:ss", Locale.US
        ).format(new Date());
    }


    private void exportRecords() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/tab-separated-values");
        intent.putExtra(Intent.EXTRA_TITLE, "pole_records.tsv");
        startActivityForResult(intent, REQUEST_EXPORT);
    }

    private void writeExport(Uri destination) {
        java.util.HashMap<String, String> memos =
            new java.util.HashMap<>();

        java.io.File memoFile =
            getFileStreamPath("pole_memos.tsv");

        if (memoFile.exists()) {
            try (BufferedReader memoReader =
                    new BufferedReader(
                        new InputStreamReader(
                            openFileInput("pole_memos.tsv"),
                            StandardCharsets.UTF_8))) {

                String memoLine;
                while ((memoLine = memoReader.readLine()) != null) {
                    String[] parts = memoLine.split("\t", 3);

                    if (parts.length >= 3
                            && !"recorded_at".equals(parts[0])) {
                        memos.put(parts[1], parts[2]);
                    }
                }
            } catch (IOException e) {
                showMessage("観察メモを読み込めませんでした");
                return;
            }
        }

        try (
            BufferedReader reader = new BufferedReader(
                new InputStreamReader(
                    openFileInput("pole_records.tsv"),
                    StandardCharsets.UTF_8));
            java.io.OutputStream output =
                getContentResolver().openOutputStream(destination, "w")
        ) {
            if (output == null) {
                showMessage("書き出し先を開けませんでした");
                return;
            }

            BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(output, StandardCharsets.UTF_8));

            writer.write(
                "recorded_at\trecord_type\tphoto_uri\tlatitude\tlongitude"
                + "\taccuracy_m\texif_status\tgps_time\tcapture_time"
                + "\tphoto_filename\tmemo");
            writer.newLine();

            String line;
            while ((line = reader.readLine()) != null) {
                String[] fields = line.split("\t", -1);

                String filename = "";
                String memo = "";

                if (fields.length >= 9
                        && "PHOTO".equals(fields[1])) {
                    try {
                        android.database.Cursor cursor =
                            getContentResolver().query(
                                Uri.parse(fields[2]),
                                new String[] {
                                    MediaStore.Images.Media.DISPLAY_NAME
                                },
                                null, null, null);

                        if (cursor != null) {
                            try {
                                if (cursor.moveToFirst()) {
                                    filename = cursor.getString(0);
                                }
                            } finally {
                                cursor.close();
                            }
                        }
                    } catch (Exception ignored) {
                        // URIから名前を取得できない場合は空欄にする
                    }

                    if (!filename.isEmpty()) {
                        String savedMemo = memos.get(filename);
                        if (savedMemo != null) {
                            memo = savedMemo;
                        }
                    }
                }

                for (int i = 0; i < 9; i++) {
                    if (i > 0) {
                        writer.write('\t');
                    }
                    if (i < fields.length) {
                        writer.write(fields[i]);
                    }
                }

                writer.write('\t');
                writer.write(filename);
                writer.write('\t');
                writer.write(
                    memo.replace('\t', ' ')
                        .replace('\r', ' ')
                        .replace('\n', ' '));
                writer.newLine();
            }

            writer.flush();
            showMessage("調査記録・写真名・観察メモを書き出しました");

        } catch (IOException e) {
            showMessage("書き出しに失敗しました");
        }
    }


    private void appendRecord(String record) {
        try (
            FileOutputStream fos =
                openFileOutput("pole_records.tsv", MODE_APPEND);
            OutputStreamWriter osw =
                new OutputStreamWriter(fos, StandardCharsets.UTF_8);
            BufferedWriter writer = new BufferedWriter(osw)
        ) {
            writer.write(record);
            writer.newLine();
        } catch (IOException e) {
            showMessage("調査記録の保存に失敗しました");
        }
    }

    private void showMessage(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onDestroy() {
        stopLocationUpdates();
        handler.removeCallbacks(clockRunnable);
        super.onDestroy();
    }
}
