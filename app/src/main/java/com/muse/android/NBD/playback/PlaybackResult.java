package com.muse.android.NBD.playback;

import com.muse.android.NBD.bean.Result;

public record PlaybackResult<T>(T request, Result result) {
}
