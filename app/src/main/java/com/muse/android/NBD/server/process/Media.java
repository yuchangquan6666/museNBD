package com.muse.android.NBD.server.process;

import androidx.media3.common.MediaMetadata;

import com.muse.android.NBD.App;
import com.muse.android.NBD.player.PlaybackSnapshot;
import com.muse.android.NBD.server.Nano;
import com.muse.android.NBD.server.Server;
import com.muse.android.NBD.server.impl.Process;
import com.muse.android.NBD.service.PlaybackService;
import com.google.gson.JsonObject;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

import fi.iki.elonen.NanoHTTPD.IHTTPSession;
import fi.iki.elonen.NanoHTTPD.Response;

public class Media implements Process {

    @Override
    public boolean isRequest(IHTTPSession session, String url) {
        return url.startsWith("/media");
    }

    @Override
    public Response doResponse(IHTTPSession session, String url, Map<String, String> files) {
        PlaybackService service = Server.get().getService();
        if (service == null) return Nano.ok("{}");
        CompletableFuture<String> future = new CompletableFuture<>();
        App.post(() -> future.complete(build(PlaybackSnapshot.capture(service.player())).toString()));
        try {
            return Nano.ok(future.get());
        } catch (Exception ignored) {
            return Nano.ok("{}");
        }
    }

    private JsonObject build(PlaybackSnapshot snapshot) {
        if (snapshot.released()) return new JsonObject();
        MediaMetadata meta = snapshot.playingMetadata();
        JsonObject result = new JsonObject();
        result.addProperty("state", snapshot.state());
        result.addProperty("speed", snapshot.speed());
        result.addProperty("duration", snapshot.duration());
        result.addProperty("position", snapshot.position());
        result.addProperty("url", snapshot.url());
        result.addProperty("title", Objects.toString(meta.title, ""));
        result.addProperty("artist", Objects.toString(meta.artist, ""));
        result.addProperty("artwork", Objects.toString(meta.artworkUri, ""));
        return result;
    }
}
