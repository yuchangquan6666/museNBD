package com.muse.android.NBD.db;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

import com.muse.android.NBD.App;
import com.muse.android.NBD.bean.Config;
import com.muse.android.NBD.bean.Device;
import com.muse.android.NBD.bean.History;
import com.muse.android.NBD.bean.Keep;
import com.muse.android.NBD.bean.Live;
import com.muse.android.NBD.bean.Site;
import com.muse.android.NBD.bean.Track;
import com.muse.android.NBD.db.dao.ConfigDao;
import com.muse.android.NBD.db.dao.DeviceDao;
import com.muse.android.NBD.db.dao.HistoryDao;
import com.muse.android.NBD.db.dao.KeepDao;
import com.muse.android.NBD.db.dao.LiveDao;
import com.muse.android.NBD.db.dao.SiteDao;
import com.muse.android.NBD.db.dao.TrackDao;

@Database(entities = {Keep.class, Site.class, Live.class, Track.class, Config.class, Device.class, History.class}, version = AppDatabase.VERSION)
public abstract class AppDatabase extends RoomDatabase {

    public static final int VERSION = 36;
    public static final String NAME = "tv";
    public static final String SYMBOL = "@@@";

    private static volatile AppDatabase instance;

    public static synchronized AppDatabase get() {
        if (instance == null) instance = create(App.get());
        return instance;
    }

    private static AppDatabase create(Context context) {
        return Room.databaseBuilder(context, AppDatabase.class, NAME)
                .addMigrations(Migrations.MIGRATION_30_31)
                .addMigrations(Migrations.MIGRATION_31_32)
                .addMigrations(Migrations.MIGRATION_32_33)
                .addMigrations(Migrations.MIGRATION_33_34)
                .addMigrations(Migrations.MIGRATION_34_35)
                .addMigrations(Migrations.MIGRATION_35_36)
                .fallbackToDestructiveMigration(true)
                .allowMainThreadQueries().build();
    }

    public abstract KeepDao getKeepDao();

    public abstract SiteDao getSiteDao();

    public abstract LiveDao getLiveDao();

    public abstract TrackDao getTrackDao();

    public abstract ConfigDao getConfigDao();

    public abstract DeviceDao getDeviceDao();

    public abstract HistoryDao getHistoryDao();
}
