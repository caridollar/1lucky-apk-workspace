package com.contoh.aplikasiku;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private static final int REQUEST_RECORD_AUDIO = 1001;

    private MediaRecorder mediaRecorder;
    private MediaPlayer mediaPlayer;

    private boolean isRecording = false;
    private boolean isPlaying = false;

    private File tempRecordingFile;
    private Uri savedMusicUri;
    private String savedDisplayName;

    private Button btnRecord;
    private Button btnPlay;
    private TextView tvStatus;
    private TextView tvFileInfo;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setGravity(Gravity.CENTER);
        rootLayout.setPadding(48, 48, 48, 48);
        rootLayout.setBackgroundColor(Color.parseColor("#121212"));

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Perekam & Pemutar Suara");
        tvTitle.setTextSize(22f);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setGravity(Gravity.CENTER);

        tvStatus = new TextView(this);
        tvStatus.setText("Status: Siap");
        tvStatus.setTextSize(16f);
        tvStatus.setTextColor(Color.parseColor("#BBBBBB"));
        tvStatus.setGravity(Gravity.CENTER);

        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        statusParams.topMargin = 24;
        tvStatus.setLayoutParams(statusParams);

        btnRecord = new Button(this);
        btnRecord.setText("Mulai Rekam");
        btnRecord.setTextSize(16f);
        btnRecord.setTextColor(Color.WHITE);
        btnRecord.setBackgroundColor(Color.parseColor("#D32F2F"));
        btnRecord.setPadding(64, 32, 64, 32);

        LinearLayout.LayoutParams recordParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        recordParams.topMargin = 48;
        btnRecord.setLayoutParams(recordParams);

        btnPlay = new Button(this);
        btnPlay.setText("Putar Rekaman");
        btnPlay.setTextSize(16f);
        btnPlay.setTextColor(Color.WHITE);
        btnPlay.setBackgroundColor(Color.parseColor("#1976D2"));
        btnPlay.setPadding(64, 32, 64, 32);
        btnPlay.setEnabled(false);
        btnPlay.setAlpha(0.5f);

        LinearLayout.LayoutParams playParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        playParams.topMargin = 24;
        btnPlay.setLayoutParams(playParams);

        tvFileInfo = new TextView(this);
        tvFileInfo.setText("Folder Publik: Music/-\nFile: -");
        tvFileInfo.setTextSize(12f);
        tvFileInfo.setTextColor(Color.parseColor("#888888"));
        tvFileInfo.setGravity(Gravity.CENTER);

        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        infoParams.topMargin = 48;
        tvFileInfo.setLayoutParams(infoParams);

        rootLayout.addView(tvTitle);
        rootLayout.addView(tvStatus);
        rootLayout.addView(btnRecord);
        rootLayout.addView(btnPlay);
        rootLayout.addView(tvFileInfo);

        setContentView(rootLayout);

        btnRecord.setOnClickListener(v -> {
            if (isPlaying) {
                stopPlayback();
            }
            if (!isRecording) {
                if (hasMicPermission()) {
                    startRecording();
                } else {
                    requestMicPermission();
                }
            } else {
                stopRecordingAndPublish();
            }
        });

        btnPlay.setOnClickListener(v -> {
            if (isRecording) {
                Toast.makeText(this, "Hentikan rekaman terlebih dahulu", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!isPlaying) {
                startPlayback();
            } else {
                stopPlayback();
            }
        });
    }

    private boolean hasMicPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestMicPermission() {
        ActivityCompat.requestPermissions(
                this,
                new String[]{Manifest.permission.RECORD_AUDIO},
                REQUEST_RECORD_AUDIO
        );
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_RECORD_AUDIO) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startRecording();
            } else {
                Toast.makeText(this, "Izin mikrofon ditolak", Toast.LENGTH_LONG).show();
                tvStatus.setText("Status: Izin mikrofon ditolak");
            }
        }
    }

    private void startRecording() {
        // Rekam dulu ke file cache internal agar MediaRecorder menulis header secara stabil
        tempRecordingFile = new File(getCacheDir(), "temp_rec_" + System.currentTimeMillis() + ".m4a");

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            mediaRecorder = new MediaRecorder(this);
        } else {
            mediaRecorder = new MediaRecorder();
        }

        try {
            mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            mediaRecorder.setAudioSamplingRate(44100);
            mediaRecorder.setAudioEncodingBitRate(128000);
            mediaRecorder.setOutputFile(tempRecordingFile.getAbsolutePath());

            mediaRecorder.prepare();
            mediaRecorder.start();

            isRecording = true;
            btnRecord.setText("Stop Rekam");
            btnRecord.setBackgroundColor(Color.parseColor("#424242"));
            setPlayButtonEnabled(false);
            tvStatus.setText("Status: Sedang merekam...");
        } catch (IOException | IllegalStateException e) {
            releaseRecorder();
            Toast.makeText(this, "Gagal merekam: " + e.getMessage(), Toast.LENGTH_LONG).show();
            tvStatus.setText("Status: Error saat merekam");
        }
    }

    private void stopRecordingAndPublish() {
        if (mediaRecorder != null) {
            try {
                mediaRecorder.stop();
            } catch (RuntimeException ignored) {
            }
            releaseRecorder();
        }

        isRecording = false;
        btnRecord.setText("Mulai Rekam");
        btnRecord.setBackgroundColor(Color.parseColor("#D32F2F"));

        if (tempRecordingFile != null && tempRecordingFile.exists() && tempRecordingFile.length() > 0) {
            savedMusicUri = saveFileToPublicMusic(tempRecordingFile);
            if (savedMusicUri != null) {
                tvStatus.setText("Status: Tersimpan ke folder Music");
                tvFileInfo.setText("Folder Publik: Music/\nFile: " + savedDisplayName);
                setPlayButtonEnabled(true);
                Toast.makeText(this, "Tersimpan di Music/" + savedDisplayName, Toast.LENGTH_SHORT).show();
            } else {
                tvStatus.setText("Status: Gagal menyimpan ke folder Music");
            }
            // Bersihkan file sementara
            if (!tempRecordingFile.delete()) {
                tempRecordingFile.deleteOnExit();
            }
        } else {
            tvStatus.setText("Status: Rekaman kosong");
        }
    }

    private Uri saveFileToPublicMusic(File sourceFile) {
        String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        // Ekstensi .m4a sesuai format AAC/MPEG_4; jika ingin .mp3 perlu encoder LAME
        savedDisplayName = "REC_" + timestamp + ".m4a";

        ContentResolver resolver = getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Audio.Media.DISPLAY_NAME, savedDisplayName);
        values.put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4");
        values.put(MediaStore.Audio.Media.IS_MUSIC, 1);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC);
            values.put(MediaStore.Audio.Media.IS_PENDING, 1);
        }

        Uri collection = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                : MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;

        Uri itemUri = resolver.insert(collection, values);
        if (itemUri == null) {
            return null;
        }

        try (FileInputStream fis = new FileInputStream(sourceFile);
             OutputStream os = resolver.openOutputStream(itemUri)) {
            if (os == null) {
                resolver.delete(itemUri, null, null);
                return null;
            }
            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = fis.read(buffer)) != -1) {
                os.write(buffer, 0, bytesRead);
            }
            os.flush();

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues publishValues = new ContentValues();
                publishValues.put(MediaStore.Audio.Media.IS_PENDING, 0);
                resolver.update(itemUri, publishValues, null, null);
            }
            return itemUri;
        } catch (IOException e) {
            resolver.delete(itemUri, null, null);
            return null;
        }
    }

    private void startPlayback() {
        if (savedMusicUri == null) {
            Toast.makeText(this, "Belum ada file rekaman", Toast.LENGTH_SHORT).show();
            return;
        }

        releasePlayer();
        mediaPlayer = new MediaPlayer();

        try {
            mediaPlayer.setDataSource(this, savedMusicUri);
            mediaPlayer.prepare();
            mediaPlayer.start();

            isPlaying = true;
            btnPlay.setText("Stop Putar");
            btnPlay.setBackgroundColor(Color.parseColor("#424242"));
            tvStatus.setText("Status: Memutar " + savedDisplayName);

            mediaPlayer.setOnCompletionListener(mp -> {
                stopPlayback();
                tvStatus.setText("Status: Selesai diputar");
            });
        } catch (IOException | IllegalStateException e) {
            releasePlayer();
            Toast.makeText(this, "Gagal memutar rekaman: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void stopPlayback() {
        releasePlayer();
        isPlaying = false;
        btnPlay.setText("Putar Rekaman");
        btnPlay.setBackgroundColor(Color.parseColor("#1976D2"));
        if (!isRecording && savedMusicUri != null) {
            tvStatus.setText("Status: Siap diputar");
        }
    }

    private void setPlayButtonEnabled(boolean enabled) {
        btnPlay.setEnabled(enabled);
        btnPlay.setAlpha(enabled ? 1.0f : 0.5f);
    }

    private void releaseRecorder() {
        if (mediaRecorder != null) {
            mediaRecorder.reset();
            mediaRecorder.release();
            mediaRecorder = null;
        }
    }

    private void releasePlayer() {
        if (mediaPlayer != null) {
            try {
                if (mediaPlayer.isPlaying()) {
                    mediaPlayer.stop();
                }
            } catch (IllegalStateException ignored) {
            }
            mediaPlayer.reset();
            mediaPlayer.release();
            mediaPlayer = null;
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (isRecording) {
            stopRecordingAndPublish();
        }
        if (isPlaying) {
            stopPlayback();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        releaseRecorder();
        releasePlayer();
    }
}
