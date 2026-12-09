package com.guchidevstudio.hydra.demo;

import android.app.Activity;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.guchidevstudio.hydra.bridge.HydraApi;
import com.guchidevstudio.hydra.bridge.HydraCallback;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;

/**
 * Prueba de hydra-bridge: buscar en YouTube Music, listar canciones,
 * reproducir con MediaPlayer y mostrar la letra sincronizada por líneas.
 * Interfaz creada por código: no depende del editor de vistas.
 */
public class MainActivity extends Activity {

    private EditText query;
    private TextView status;
    private TextView lyrics;
    private Button pause;
    private final ArrayList<String> titles = new ArrayList<String>();
    private final ArrayList<JSONObject> songs = new ArrayList<JSONObject>();
    private ArrayAdapter<String> adapter;
    private MediaPlayer player;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        HydraApi.init(this);
        HydraApi.setLanguage("es");
        setContentView(buildUi());
    }

    private View buildUi() {
        int pad = dp(12);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(Color.parseColor("#101418"));

        TextView title = text("HyDra Bridge - prueba", 20, Color.WHITE);
        root.addView(title);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        query = new EditText(this);
        query.setHint("Canción o artista");
        query.setTextColor(Color.WHITE);
        query.setHintTextColor(Color.GRAY);
        query.setSingleLine(true);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                search();
                return true;
            }
        });
        row.addView(query, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button go = new Button(this);
        go.setText("Buscar");
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { search(); }
        });
        row.addView(go);
        root.addView(row);

        status = text(HydraApi.version(), 14, Color.parseColor("#9AA4AE"));
        root.addView(status);

        pause = new Button(this);
        pause.setText("Pausa");
        pause.setEnabled(false);
        pause.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { togglePause(); }
        });
        root.addView(pause);

        ListView list = new ListView(this);
        adapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, titles) {
            @Override
            public View getView(int position, View convertView, android.view.ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                ((TextView) v.findViewById(android.R.id.text1)).setTextColor(Color.WHITE);
                return v;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> p, View v, int position, long id) { play(songs.get(position)); }
        });
        root.addView(list, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        lyrics = text("", 14, Color.parseColor("#C8E6FF"));
        lyrics.setMaxLines(8);
        root.addView(lyrics);
        return root;
    }

    private void search() {
        String q = query.getText().toString().trim();
        if (q.isEmpty()) return;
        status.setText("Buscando...");
        HydraApi.search(q, "SONGS", new HydraCallback() {
            @Override
            public void onResult(String json) {
                try {
                    JSONArray arr = new JSONArray(json);
                    titles.clear();
                    songs.clear();
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject item = arr.getJSONObject(i);
                        JSONObject song = item.optJSONObject("song");
                        if (song == null) continue;
                        songs.add(song);
                        titles.add(song.optString("title") + "\n" + song.optString("artist") + "  " + song.optString("durationText", ""));
                    }
                    adapter.notifyDataSetChanged();
                    status.setText(songs.size() + " canciones");
                } catch (Exception e) {
                    status.setText("JSON: " + e.getMessage());
                }
            }

            @Override
            public void onError(String message) {
                status.setText("Error: " + message);
            }
        });
    }

    private void play(final JSONObject song) {
        final String videoId = song.optString("videoId");
        final String name = song.optString("title");
        final String artist = song.optString("artist");
        status.setText("Resolviendo stream: " + name);
        lyrics.setText("");
        HydraApi.stream(videoId, new HydraCallback() {
            @Override
            public void onResult(String json) {
                try {
                    releasePlayer();
                    player = new MediaPlayer();
                    player.setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
                    HydraApi.setDataSource(getApplicationContext(), player, json);
                    player.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                        @Override
                        public void onPrepared(MediaPlayer mp) {
                            mp.start();
                            status.setText("Reproduciendo: " + name + " - " + artist);
                            pause.setEnabled(true);
                            pause.setText("Pausa");
                            loadLyrics(videoId, name, artist, mp.getDuration());
                        }
                    });
                    player.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                        @Override
                        public boolean onError(MediaPlayer mp, int what, int extra) {
                            status.setText("MediaPlayer error " + what + "/" + extra);
                            return true;
                        }
                    });
                    player.prepareAsync();
                } catch (Exception e) {
                    status.setText("Reproductor: " + e);
                }
            }

            @Override
            public void onError(String message) {
                status.setText("Stream: " + message);
            }
        });
    }

    private void loadLyrics(String videoId, String name, String artist, long durationMs) {
        HydraApi.lyrics(videoId, name, artist, durationMs, new HydraCallback() {
            @Override
            public void onResult(String json) {
                try {
                    JSONObject o = new JSONObject(json);
                    JSONArray lines = o.optJSONArray("lines");
                    StringBuilder sb = new StringBuilder("Letra (" + o.optString("source") + "):\n");
                    for (int i = 0; lines != null && i < lines.length() && i < 40; i++) {
                        String t = lines.getJSONObject(i).optString("text");
                        if (!t.isEmpty()) sb.append(t).append('\n');
                    }
                    lyrics.setText(sb.toString());
                } catch (Exception e) {
                    lyrics.setText("Letra: " + e.getMessage());
                }
            }

            @Override
            public void onError(String message) {
                lyrics.setText("Sin letra: " + message);
            }
        });
    }

    private void togglePause() {
        if (player == null) return;
        if (player.isPlaying()) {
            player.pause();
            pause.setText("Seguir");
        } else {
            player.start();
            pause.setText("Pausa");
        }
    }

    private void releasePlayer() {
        if (player != null) {
            try { player.release(); } catch (Exception ignored) { }
            player = null;
        }
    }

    @Override
    protected void onDestroy() {
        HydraApi.cancelAll();
        releasePlayer();
        super.onDestroy();
    }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setPadding(0, dp(6), 0, dp(6));
        return t;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
