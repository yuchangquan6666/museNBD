package com.muse.android.NBD.playback.live;

import androidx.annotation.Nullable;
import androidx.media3.common.MediaMetadata;

import com.muse.android.NBD.bean.Channel;
import com.muse.android.NBD.bean.EpgData;
import com.muse.android.NBD.bean.Group;
import com.muse.android.NBD.bean.Result;

import java.time.ZoneId;

public interface LivePlaybackHost {

    int getGroupCount();

    int getGroupPosition();

    Group getGroup(int position);

    boolean isPlayerLive();

    boolean hasPlaybackSession();

    boolean isPlaybackServiceReady();

    void restorePlaybackKey(@Nullable String key);

    long getPlayerPosition();

    ZoneId getZoneId();

    void onCatchupRequested();

    void preparePlaybackForRefresh();

    void stopPlaybackForRefresh();

    default void openPush(String target) {
        throw new UnsupportedOperationException();
    }

    void startPlayback(Result result, long position, MediaMetadata metadata);

    void resetPlaybackForError(String msg);

    void renderGroupSelection(Group group);

    void renderGroupChannels(Group group);

    void renderChannelSelection(Channel channel);

    void renderLineSelection(Channel channel, boolean show);

    void renderEpgSelection(EpgData data);

    void renderPlaybackMetadata(MediaMetadata metadata);

    void showProgress();
}
