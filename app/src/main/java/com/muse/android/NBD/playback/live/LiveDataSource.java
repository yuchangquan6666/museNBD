package com.muse.android.NBD.playback.live;

public interface LiveDataSource {

    void getUrl(LivePlayRequest request);

    void cancelUrl();
}
