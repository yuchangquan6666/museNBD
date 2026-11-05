package com.muse.android.NBD.event;

import com.muse.android.NBD.bean.Config;
import com.muse.android.NBD.bean.Device;
import com.muse.android.NBD.bean.History;

import org.greenrobot.eventbus.EventBus;

public record CastEvent(Config config, Device device, History history) {

    public static void post(Config config, Device device, History history) {
        EventBus.getDefault().post(new CastEvent(config, device, history));
    }
}
