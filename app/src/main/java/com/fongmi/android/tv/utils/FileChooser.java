package com.fongmi.android.tv.utils;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.Log;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.Nullable;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.ui.activity.FileActivity;
import com.github.catvod.utils.Crypto;
import com.github.catvod.utils.Path;
import com.github.catvod.utils.Task;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

public final class FileChooser {

    // P6（5.8.18.12）：物化配置时同目录 jar/ 的拷贝日志都走这个 tag，便于与 muse_cfg_* 区分 grep
    private static final String JAR_TAG = "muse_cfg_jar";
    // P6：jar/ 一般只有几百 KB；超过该体积只记警告、不拦拷贝、不让选配置失败
    private static final long JAR_WARN_BYTES = 50L * 1024 * 1024;

    private final ActivityResultLauncher<Intent> launcher;

    public static FileChooser from(ActivityResultLauncher<Intent> launcher) {
        return new FileChooser(launcher);
    }

    private FileChooser(ActivityResultLauncher<Intent> launcher) {
        this.launcher = launcher;
    }

    // 选中的本地文件落在应用私有 files 目录而非 cache：cache 会被系统/用户清理，
    // 配置 URL 一旦指向被清掉的文件，下次启动本地服务回 "File not found"，Gson 报第 1 行第 7 列
    public static File getStoreDir() {
        return Path.files("chooser");
    }

    // 应用自己 files/cache 目录下的 file:// 无需任何存储权限即可读取
    public static boolean isAppFile(String url) {
        if (url == null || !url.startsWith("file://")) return false;
        String path = url.substring("file://".length());
        return path.startsWith(Path.files().getAbsolutePath()) || path.startsWith(Path.cache().getAbsolutePath());
    }

    public void show() {
        show("*/*", new String[]{"*/*"});
    }

    public void show(String[] mimeTypes) {
        show("*/*", mimeTypes);
    }

    public void show(String mimeType, String[] mimeTypes) {
        Intent intent = createIntent(mimeType, mimeTypes);
        launcher.launch(useInternal(intent) ? intent.setClass(App.get(), FileActivity.class) : intent);
    }

    private static Intent createIntent(String mimeType, String[] mimeTypes) {
        return new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .setType(mimeType)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes)
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
                .putExtra("android.content.extra.SHOW_ADVANCED", true)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }

    private static boolean useInternal(Intent intent) {
        if (Util.isLeanback()) return true;
        List<ResolveInfo> resolveInfos = App.get().getPackageManager().queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY);
        return resolveInfos.stream().noneMatch(FileChooser::isUsable);
    }

    private static boolean isUsable(ResolveInfo resolveInfo) {
        String packageName = resolveInfo.activityInfo == null ? null : resolveInfo.activityInfo.packageName;
        return packageName != null && !packageName.contains("frameworkpackagestubs");
    }

    public static void getUri(ActivityResult result, Consumer<Uri> callback) {
        if (result.getResultCode() == Activity.RESULT_OK) getUri(result.getData(), callback);
    }

    public static void getUri(@Nullable Intent data, Consumer<Uri> callback) {
        Uri uri = data == null ? null : data.getData();
        if (isFileSource(uri) && persistReadPermission(data, uri)) callback.accept(uri);
    }

    public static boolean persistReadPermission(@Nullable Intent data, Uri uri) {
        int grants = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION;
        if (data == null || !ContentResolver.SCHEME_CONTENT.equalsIgnoreCase(uri.getScheme()) || (data.getFlags() & grants) != grants) return true;
        try {
            App.get().getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException | IllegalArgumentException e) {
            Notify.show(Notify.getError(R.string.error_file_open, e));
            return false;
        }
        return true;
    }

    public static void getFileUri(ActivityResult result, Consumer<Uri> callback) {
        if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) getFileUri(result.getData().getData(), callback);
    }

    public static void getFileUri(ActivityResult result, Consumer<Uri> callback, Runnable onFailure) {
        if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) getFileUri(result.getData().getData(), callback, onFailure);
    }

    public static void getFileUri(@Nullable Uri uri, Consumer<Uri> callback) {
        // 默认 onFailure 不再是空实现：调用方没传处理时至少留一行日志，失败不再彻底静默
        getFileUri(uri, callback, () -> Log.w("muse_cfg_file", "getFileUri failed, caller gave no onFailure handler"));
    }

    public static void getFileUri(@Nullable Uri uri, Consumer<Uri> callback, Runnable onFailure) {
        if (!isFileSource(uri)) return;
        Task.execute(() -> resolveFileUri(uri, callback, onFailure));
    }

    private static void resolveFileUri(Uri uri, Consumer<Uri> callback, Runnable onFailure) {
        try {
            Uri file = resolveFileUri(uri);
            App.post(() -> callback.accept(file));
        } catch (IOException | SecurityException | IllegalArgumentException e) {
            App.post(() -> {
                Notify.show(Notify.getError(R.string.error_file_open, e));
                onFailure.run();
            });
        }
    }

    private static Uri resolveFileUri(Uri uri) throws IOException {
        File file = getLocalFile(uri);
        return file == null ? materialize(uri, getStoreFile(uri)) : Uri.fromFile(file);
    }

    @Nullable
    public static File getLocalFile(Uri uri) {
        try {
            String path = getLocalPath(App.get(), uri);
            if (TextUtils.isEmpty(path)) return null;
            File file = new File(path);
            return file.isFile() && file.canRead() ? file : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Nullable
    private static String getLocalPath(Context context, Uri uri) {
        if (DocumentsContract.isDocumentUri(context, uri)) return getDocumentPath(context, uri);
        if (ContentResolver.SCHEME_CONTENT.equalsIgnoreCase(uri.getScheme())) return getDataColumn(context, uri);
        if (ContentResolver.SCHEME_FILE.equalsIgnoreCase(uri.getScheme())) return uri.getPath();
        return null;
    }

    @Nullable
    private static String getDocumentPath(Context context, Uri uri) {
        String docId = DocumentsContract.getDocumentId(uri);
        String[] split = docId.split(":", 2);
        if (isExternalStorageDocument(uri)) return getExternalStoragePath(docId, split);
        if (isDownloadsDocument(uri)) return getDownloadPath(context, docId);
        if (isMediaDocument(uri)) return getMediaPath(context, split);
        return null;
    }

    @Nullable
    private static String getExternalStoragePath(String docId, String[] split) {
        if (split.length < 2) return null;
        if ("primary".equalsIgnoreCase(split[0])) return new File(Environment.getExternalStorageDirectory(), split[1]).getPath();
        return "/storage/" + docId.replace(":", "/");
    }

    @Nullable
    private static String getDownloadPath(Context context, String docId) {
        try {
            if (docId.startsWith("raw:")) return docId.substring(4);
            boolean mediaStoreId = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && docId.startsWith("msf:");
            long id = Long.parseLong(mediaStoreId ? docId.substring(4) : docId);
            Uri download = mediaStoreId ? ContentUris.withAppendedId(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL), id) : ContentUris.withAppendedId(Uri.parse("content://downloads/public_downloads"), id);
            return getMediaStorePath(context, download);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Nullable
    private static String getMediaPath(Context context, String[] split) {
        if (split.length < 2) return null;
        Uri contentUri = getMediaUri(split[0]);
        return getMediaStorePath(context, ContentUris.withAppendedId(contentUri, Long.parseLong(split[1])));
    }

    // P8（5.8.18.13）：先查 DATA 列，取不到（Android 10+ 对非自有文件基本返回 null）再查
    // MediaStore RELATIVE_PATH＋DISPLAY_NAME，拼出 /storage/emulated/0/<相对路径><文件名> 的真实路径。
    // DATA 列为 null 时不得直接判死刑，必须先试 RELATIVE_PATH。
    @Nullable
    private static String getMediaStorePath(Context context, Uri uri) {
        String data = getDataColumn(context, uri);
        if (!TextUtils.isEmpty(data)) return data;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null;
        String[] projection = {MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DISPLAY_NAME};
        try (Cursor cursor = context.getContentResolver().query(uri, projection, null, null, null)) {
            if (cursor == null || !cursor.moveToFirst()) return null;
            String relativePath = cursor.getString(cursor.getColumnIndexOrThrow(projection[0]));
            String name = cursor.getString(cursor.getColumnIndexOrThrow(projection[1]));
            if (TextUtils.isEmpty(relativePath) || TextUtils.isEmpty(name)) return null;
            if (relativePath.contains("..") || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.indexOf('\0') >= 0) return null;
            String joined = relativePath.endsWith("/") ? relativePath + name : relativePath + "/" + name;
            return new File(Environment.getExternalStorageDirectory(), joined).getPath();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Uri getMediaUri(String type) {
        String volume = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? MediaStore.VOLUME_EXTERNAL : "external";
        return switch (type) {
            case "image" -> MediaStore.Images.Media.getContentUri(volume);
            case "video" -> MediaStore.Video.Media.getContentUri(volume);
            case "audio" -> MediaStore.Audio.Media.getContentUri(volume);
            default -> MediaStore.Files.getContentUri(volume);
        };
    }

    @Nullable
    private static String getDataColumn(Context context, Uri uri) {
        String[] projection = {MediaStore.MediaColumns.DATA};
        try (Cursor cursor = context.getContentResolver().query(uri, projection, null, null, null)) {
            return cursor == null || !cursor.moveToFirst() ? null : cursor.getString(cursor.getColumnIndexOrThrow(projection[0]));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static File getStoreFile(Uri uri) {
        String name = getFileName(uri);
        File dir = new File(getStoreDir(), Crypto.md5(uri.toString()));
        return new File(dir, name == null ? "file" : name);
    }

    @Nullable
    private static String getFileName(Uri uri) {
        String name = FileUtil.getDisplayName(uri, "");
        int separator = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        name = name.substring(separator + 1).replace('\0', '_');
        return TextUtils.isEmpty(name) || ".".equals(name) || "..".equals(name) ? null : name;
    }

    private static Uri materialize(Uri uri, File target) throws IOException {
        // P9（5.8.18.13）：物化入口先记源 URI 形态——docId 只记形态（volume＋路径深度），不记完整路径段，
        // 不把用户目录全路径打进日志；非文档 URI 时 docId 记 n/a。
        // P11（5.8.18.14）：末尾补一位权限态 allFiles（1＝已有“所有文件访问权限”），下次日志直接可见权限态。
        Log.d(JAR_TAG, "muse_cfg_jar source scheme=" + uri.getScheme() + " authority=" + uri.getAuthority() + " docId=" + sourceDocIdShape(uri) + " allFiles=" + (PermissionUtil.hasAllFiles() ? 1 : 0));
        Path.writeAtomically(target, uri);
        // P6（5.8.18.12，共享层）：配置物化到私有副本目录时，把源目录下的 jar/ 一并递归拷到
        // 副本目录的 jar/，否则配置里的相对引用（spider 等）在应用侧断裂。只拷 jar/，不拷整个源目录。
        // 本方法跑在既有物化线程（Task.execute）上；jar 拷贝任何失败都只记日志，绝不让选配置失败。
        copySiblingJarDir(uri, target.getParentFile());
        return Uri.fromFile(target);
    }

    // P6：jar/ 拷贝的一条待拷项；sourceFile 与 childDocId 二选一
    private static final class JarEntry {
        final String relPath;
        final File sourceFile;
        final String childDocId;
        final long size;

        JarEntry(String relPath, File sourceFile, long size) {
            this.relPath = relPath;
            this.sourceFile = sourceFile;
            this.childDocId = null;
            this.size = size;
        }

        JarEntry(String relPath, String childDocId, long size) {
            this.relPath = relPath;
            this.sourceFile = null;
            this.childDocId = childDocId;
            this.size = size;
        }
    }

    private static void copySiblingJarDir(Uri uri, File storeDir) {
        if (storeDir == null) return;
        try {
            List<JarEntry> entries = collectSiblingJarEntries(uri);
            if (entries == null) return; // 已在收集侧记过日志（无 jar/ 或提供方不支持枚举）
            File jarTarget = new File(storeDir, "jar");
            long total = 0;
            for (JarEntry entry : entries) total += Math.max(0, entry.size);
            Log.d(JAR_TAG, "muse_cfg_jar copy jar files=" + entries.size() + " bytes=" + total);
            if (total > JAR_WARN_BYTES) Log.w(JAR_TAG, "muse_cfg_jar large jar dir bytes=" + total + " files=" + entries.size());
            Set<String> kept = new HashSet<>();
            long copiedBytes = 0;
            int copied = 0;
            for (JarEntry entry : entries) {
                try {
                    File target = new File(jarTarget, entry.relPath);
                    if (entry.sourceFile != null) Path.writeAtomically(target, entry.sourceFile);
                    else copyDocumentEntry(uri.getAuthority(), entry, target);
                    kept.add(entry.relPath);
                    copied++;
                    copiedBytes += target.length();
                } catch (IOException | RuntimeException e) {
                    Log.w(JAR_TAG, "muse_cfg_jar copy failed rel=" + entry.relPath + " err=" + e);
                }
            }
            int pruned = pruneStaleJarFiles(jarTarget, kept);
            Log.d(JAR_TAG, "muse_cfg_jar copied files=" + copied + " bytes=" + copiedBytes + " pruned=" + pruned);
        } catch (RuntimeException e) {
            Log.w(JAR_TAG, "muse_cfg_jar copy aborted, single-file fallback err=" + e);
        }
    }

    // P6：按源 URI 的形态收集同目录 jar/ 下的全部文件；返回 null 表示本次不拷 jar/（已记日志）
    @Nullable
    private static List<JarEntry> collectSiblingJarEntries(Uri uri) {
        if (ContentResolver.SCHEME_FILE.equalsIgnoreCase(uri.getScheme())) {
            File parent = new File(uri.getPath()).getParentFile();
            File jarDir = parent == null ? null : new File(parent, "jar");
            if (jarDir == null || !jarDir.isDirectory()) {
                Log.d(JAR_TAG, "muse_cfg_jar no jar dir beside config");
                return null;
            }
            List<JarEntry> entries = new ArrayList<>();
            collectLocalJarEntries(jarDir, "", entries);
            return entries;
        }
        // P8（5.8.18.13，5.8.18.14 前移至外部存储文档分支之前）：仍解析不到真实路径的 content:// 先走这条——
        // 下载文档（msf:）／媒体文档经 getMediaStorePath 的 RELATIVE_PATH 补齐后已能解析出真实路径，
        // 直接对父目录的 jar/ 做本地递归收集、走普通 File I/O，不走文档枚举。一旦 getLocalPath 能解析，
        // getLocalFile 也直接返回文件、根本不走物化，spider 直接用原目录，连拷都不用拷。
        // 前移后外部存储文档 URI 也先过这条：有“所有文件访问权限”（P10 已拿）时 jarDir.isDirectory()
        // 为真，直接本地收集，不再走文档枚举；没权限时 isDirectory() 为假，只记一行“无 jar/”后落到
        // 下面的外部存储文档分支走文档枚举（抛 SecurityException 是预期行为，真正修好靠 P10 的权限，
        // 不靠这一移）。非外部存储文档 URI 仍按原口径：无 jar/ 即记一行返回，不落到后面的文档分支。
        String localPath = getLocalPath(App.get(), uri);
        if (localPath != null) {
            File parent = new File(localPath).getParentFile();
            File jarDir = parent == null ? null : new File(parent, "jar");
            if (jarDir != null && jarDir.isDirectory()) {
                List<JarEntry> entries = new ArrayList<>();
                collectLocalJarEntries(jarDir, "", entries);
                return entries;
            }
            Log.d(JAR_TAG, "muse_cfg_jar no jar dir beside config");
            if (!isExternalStorageDocument(uri)) return null;
        }
        if (DocumentsContract.isDocumentUri(App.get(), uri) && isExternalStorageDocument(uri)) {
            // 外部存储文档提供方：docId 是 "primary:相对路径/文件名" 的路径形态，可据此拼出同目录 jar/ 的 docId
            String docId = DocumentsContract.getDocumentId(uri);
            String[] split = docId.split(":", 2);
            if (split.length < 2) {
                Log.w(JAR_TAG, "muse_cfg_jar cannot enumerate jar dir, single-file fallback docId=" + docId);
                return null;
            }
            String rel = split[1];
            int slash = rel.lastIndexOf('/');
            String parentRel = slash < 0 ? "" : rel.substring(0, slash);
            String jarDocId = split[0] + ":" + (parentRel.isEmpty() ? "jar" : parentRel + "/jar");
            try {
                List<JarEntry> entries = new ArrayList<>();
                collectDocumentJarEntries(uri.getAuthority(), jarDocId, "", entries);
                return entries;
            } catch (FileNotFoundException e) {
                Log.d(JAR_TAG, "muse_cfg_jar no jar dir beside config");
                return null;
            } catch (IOException | RuntimeException e) {
                Log.w(JAR_TAG, "muse_cfg_jar cannot enumerate jar dir, single-file fallback err=" + e);
                return null;
            }
        }
        // P8（5.8.18.13）：第三方提供方的 document URI——仅当 docId 是 volume:path 路径形态时才拼父段
        // jar/ 子文档枚举；否则记明原因跳过，不硬猜路径、不静默跳过。
        if (DocumentsContract.isDocumentUri(App.get(), uri)) {
            String docId = DocumentsContract.getDocumentId(uri);
            String[] split = docId.split(":", 2);
            if (split.length == 2 && isVolumePathDocId(split)) {
                String rel = split[1];
                int slash = rel.lastIndexOf('/');
                String parentRel = slash < 0 ? "" : rel.substring(0, slash);
                String jarDocId = split[0] + ":" + (parentRel.isEmpty() ? "jar" : parentRel + "/jar");
                try {
                    List<JarEntry> entries = new ArrayList<>();
                    collectDocumentJarEntries(uri.getAuthority(), jarDocId, "", entries);
                    return entries;
                } catch (FileNotFoundException e) {
                    Log.d(JAR_TAG, "muse_cfg_jar no jar dir beside config");
                    return null;
                } catch (IOException | RuntimeException e) {
                    Log.w(JAR_TAG, "muse_cfg_jar cannot enumerate jar dir, single-file fallback scheme=" + uri.getScheme() + " authority=" + uri.getAuthority() + " docId=" + docIdShape(docId) + " err=" + e);
                    return null;
                }
            }
            Log.w(JAR_TAG, "muse_cfg_jar cannot enumerate jar dir, single-file fallback scheme=" + uri.getScheme() + " authority=" + uri.getAuthority() + " docId=" + docIdShape(docId));
            return null;
        }
        // 其余形态（普通 content://、下载／媒体文档提供方）：拿不到同目录的枚举口子，不硬猜、不失败
        Log.w(JAR_TAG, "muse_cfg_jar cannot enumerate jar dir, single-file fallback scheme=" + uri.getScheme() + " authority=" + uri.getAuthority());
        return null;
    }

    private static void collectLocalJarEntries(File dir, String prefix, List<JarEntry> out) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File file : files) {
            String rel = prefix.isEmpty() ? file.getName() : prefix + "/" + file.getName();
            if (file.isDirectory()) collectLocalJarEntries(file, rel, out);
            else if (file.isFile()) out.add(new JarEntry(rel, file, file.length()));
        }
    }

    private static void collectDocumentJarEntries(String authority, String jarDocId, String prefix, List<JarEntry> out) throws IOException {
        Uri childrenUri = DocumentsContract.buildChildDocumentsUri(authority, jarDocId);
        String[] projection = {DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE};
        Cursor cursor = App.get().getContentResolver().query(childrenUri, projection, null, null, null);
        // 注意：query() 不声明受检异常，此处不得 catch FileNotFoundException／IOException（真机编译报错）。
        // 提供方抛出的 FileNotFoundException（jar/ 不存在）经 Binder 原样上抛，本方法已声明 throws IOException，
        // 由调用方 collectSiblingJarEntries 的 catch (FileNotFoundException) 接住记“无 jar/”行。
        if (cursor == null) throw new IOException("null cursor for " + jarDocId);
        try (cursor) {
            int idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID);
            int nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME);
            int mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE);
            int sizeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE);
            while (cursor.moveToNext()) {
                String childDocId = cursor.getString(idCol);
                String name = cursor.getString(nameCol);
                String mime = cursor.getString(mimeCol);
                long size = cursor.isNull(sizeCol) ? 0 : cursor.getLong(sizeCol);
                if (!isSafeJarName(name) || childDocId == null) continue;
                String rel = prefix.isEmpty() ? name : prefix + "/" + name;
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) collectDocumentJarEntries(authority, childDocId, rel, out);
                else out.add(new JarEntry(rel, childDocId, size));
            }
        }
    }

    // P8（5.8.18.13）：第三方提供方 docId 须是 volume:path 路径形态才可拼 jar/ 子文档——
    // volume 段只含字母数字／下划线／连字符／点（包名形 volume 如 com.example.app 在内），不含分隔符；
    // 路径段非空、不以 / 开头（绝对路径不猜）、不是纯数字 id
    //（msf:123 这类数字 id 是 MediaStore 行号，不是路径）、不含 ".." 与空字符。
    private static boolean isVolumePathDocId(String[] split) {
        if (split.length != 2) return false;
        String volume = split[0];
        String path = split[1];
        if (TextUtils.isEmpty(volume) || TextUtils.isEmpty(path)) return false;
        for (int i = 0; i < volume.length(); i++) {
            char c = volume.charAt(i);
            if (!(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_' || c == '-' || c == '.')) return false;
        }
        if (path.startsWith("/") || path.contains("..") || path.indexOf('\0') >= 0) return false;
        boolean allDigits = true;
        for (int i = 0; i < path.length(); i++) {
            if (path.charAt(i) < '0' || path.charAt(i) > '9') { allDigits = false; break; }
        }
        return !allDigits;
    }

    // P8／P9（5.8.18.13）：docId 只记形态——volume 段原样＋路径深度，不记任何路径段，不把用户目录打进日志。
    // 无冒号的 docId 记 opaque；null 记 null。
    private static String docIdShape(String docId) {
        if (docId == null) return "null";
        int colon = docId.indexOf(':');
        if (colon < 0) return "opaque";
        String rest = docId.substring(colon + 1);
        int depth = rest.isEmpty() ? 0 : rest.split("/").length;
        return docId.substring(0, colon) + ":path(depth=" + depth + ")";
    }

    // P9（5.8.18.13）：materialize 入口的源 URI 形态——非文档 URI 时 docId 记 n/a。
    private static String sourceDocIdShape(Uri uri) {
        try {
            if (!DocumentsContract.isDocumentUri(App.get(), uri)) return "n/a";
            return docIdShape(DocumentsContract.getDocumentId(uri));
        } catch (RuntimeException e) {
            return "unknown";
        }
    }

    // P6：提供方给的显示名只允许当单级文件名用，含分隔符／空／"."／".." 的一律跳过，防路径逃逸
    private static boolean isSafeJarName(String name) {
        return name != null && !name.isEmpty() && !".".equals(name) && !"..".equals(name)
                && name.indexOf('/') < 0 && name.indexOf('\\') < 0 && name.indexOf('\0') < 0;
    }

    private static void copyDocumentEntry(String authority, JarEntry entry, File target) throws IOException {
        Uri childUri = DocumentsContract.buildDocumentUri(authority, entry.childDocId);
        try (InputStream input = App.get().getContentResolver().openInputStream(childUri)) {
            if (input == null) throw new IOException("null stream for " + entry.relPath);
            Path.writeAtomically(target, input);
        }
    }

    // P6：重选刷新——目标 jar/ 里源端已不存在的旧文件清掉；返回清掉的文件数
    private static int pruneStaleJarFiles(File jarTarget, Set<String> kept) {
        if (!jarTarget.isDirectory()) return 0;
        return pruneStaleJarFiles(jarTarget, "", kept);
    }

    private static int pruneStaleJarFiles(File dir, String prefix, Set<String> kept) {
        int pruned = 0;
        File[] files = dir.listFiles();
        if (files == null) return 0;
        for (File file : files) {
            String rel = prefix.isEmpty() ? file.getName() : prefix + "/" + file.getName();
            if (file.isDirectory()) {
                pruned += pruneStaleJarFiles(file, rel, kept);
                if (file.list() != null && file.list().length == 0) file.delete();
            } else if (!kept.contains(rel) && file.delete()) {
                pruned++;
            }
        }
        return pruned;
    }

    private static boolean isExternalStorageDocument(Uri uri) {
        return "com.android.externalstorage.documents".equals(uri.getAuthority());
    }

    private static boolean isDownloadsDocument(Uri uri) {
        return "com.android.providers.downloads.documents".equals(uri.getAuthority());
    }

    private static boolean isMediaDocument(Uri uri) {
        return "com.android.providers.media.documents".equals(uri.getAuthority());
    }

    public static boolean isFileSource(@Nullable Uri uri) {
        if (uri == null) return false;
        String scheme = uri.getScheme();
        return ContentResolver.SCHEME_CONTENT.equalsIgnoreCase(scheme) || ContentResolver.SCHEME_FILE.equalsIgnoreCase(scheme);
    }

    public static boolean isLiveSource(@Nullable Intent intent) {
        if (intent == null || !isFileSource(intent.getData())) return false;
        String path = FileUtil.getDisplayName(intent.getData()).toLowerCase(Locale.ROOT);
        if (path.endsWith(".m3u")) return true;
        if (!"text/plain".equalsIgnoreCase(intent.getType())) return false;
        String extension = path.substring(path.lastIndexOf('.') + 1);
        return switch (extension) {
            case "strm", "m3u8", "mpd", "torrent", "mp4", "mkv", "flv", "mp3", "m4a", "aac", "ts", "webm", "mov", "avi", "wav", "ogg", "wmv", "iso", "m2ts" -> false;
            default -> true;
        };
    }
}
