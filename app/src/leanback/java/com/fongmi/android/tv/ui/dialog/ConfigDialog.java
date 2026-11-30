package com.fongmi.android.tv.ui.dialog;

import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.view.inputmethod.EditorInfo;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.FragmentActivity;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.WallConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.databinding.DialogConfigBinding;
import com.fongmi.android.tv.event.ServerEvent;
import com.fongmi.android.tv.impl.ConfigListener;
import com.fongmi.android.tv.ui.custom.CustomTextListener;
import com.fongmi.android.tv.utils.FileChooser;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.PermissionUtil;
import com.fongmi.android.tv.utils.UrlUtil;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

public class ConfigDialog extends BaseAlertDialog {

    private static final String TAG = "muse_cfg_dialog";

    private DialogConfigBinding binding;
    private boolean append = true;
    private boolean edit;
    private String url;
    private int type;

    public static ConfigDialog create() {
        return new ConfigDialog();
    }

    public ConfigDialog vod() {
        type = 0;
        return this;
    }

    public ConfigDialog live() {
        type = 1;
        return this;
    }

    public ConfigDialog wall() {
        type = 2;
        return this;
    }

    public ConfigDialog edit() {
        edit = true;
        return this;
    }

    public void show(FragmentActivity activity) {
        show(activity.getSupportFragmentManager(), null);
    }

    @Override
    protected ViewBinding getBinding() {
        return binding = DialogConfigBinding.inflate(getLayoutInflater());
    }

    @Override
    protected MaterialAlertDialogBuilder getBuilder() {
        return builder().setView(getBinding().getRoot());
    }

    @Override
    protected void initView() {
        binding.text.setText(url = getUrl());
        binding.text.setSelection(TextUtils.isEmpty(url) ? 0 : url.length());
        binding.positive.setText(edit ? R.string.dialog_edit : R.string.dialog_positive);
    }

    @Override
    protected void initEvent() {
        binding.phone.setOnClickListener(view -> LocalConnectDialog.show(requireActivity(), "settings"));
        binding.choose.setOnClickListener(this::onChoose);
        binding.positive.setOnClickListener(this::onPositive);
        binding.negative.setOnClickListener(this::onNegative);
        binding.text.addTextChangedListener(new CustomTextListener() {
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                detect(s.toString());
            }
        });
        binding.text.setOnEditorActionListener((textView, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) binding.positive.performClick();
            return true;
        });
    }

    private String getUrl() {
        return switch (type) {
            case 0 -> VodConfig.getUrl();
            case 1 -> LiveConfig.getUrl();
            case 2 -> WallConfig.getUrl();
            default -> "";
        };
    }

    // P10（5.8.18.14）：点播／直播行选配置文件前，先拿“所有文件访问权限”。
    // 已有直接走选文件；没有先弹一句大白话说明为什么要这个权限，再跳系统设置页。
    // 回调里无论允许与否都继续打开选文件器（拒绝／取消走今天的老路，不循环、不在同一次点按里反复弹）。
    // 壁纸（type 2）配置不带 spider jar，直通选文件，不走这道门。
    // 权限流程本身抛错不得阻断选文件；只在用户点选文件这一刻查，不在启动／加载时弹。
    private void onChoose(View view) {
        if (type == 2 || PermissionUtil.hasAllFiles()) {
            showChooser();
            return;
        }
        try {
            new MaterialAlertDialogBuilder(requireActivity())
                    .setMessage(R.string.muse_cfg_allfiles_why)
                    .setPositiveButton(R.string.muse_cfg_allfiles_go, (dialog, which) -> requestAllFilesAndShow())
                    .setNegativeButton(R.string.muse_cfg_allfiles_skip, (dialog, which) -> showChooser())
                    .setOnCancelListener(dialog -> showChooser())
                    .show();
        } catch (RuntimeException e) {
            Log.w(TAG, "muse_cfg_allfiles gate failed, opening chooser anyway err=" + e);
            showChooser();
        }
    }

    private void requestAllFilesAndShow() {
        try {
            PermissionUtil.requestFile(requireActivity(), granted -> showChooser());
        } catch (RuntimeException e) {
            Log.w(TAG, "muse_cfg_allfiles request failed, opening chooser anyway err=" + e);
            showChooser();
        }
    }

    private void showChooser() {
        try {
            if (!isAdded()) return;
            FileChooser.from(launcher).show();
        } catch (RuntimeException e) {
            Log.w(TAG, "muse_cfg_allfiles chooser failed err=" + e);
        }
    }

    private void detect(String s) {
        if (append && "h".equalsIgnoreCase(s)) {
            append = false;
            binding.text.append("ttp://");
        } else if (append && "f".equalsIgnoreCase(s)) {
            append = false;
            binding.text.append("ile://");
        } else if (append && "a".equalsIgnoreCase(s)) {
            append = false;
            binding.text.append("ssets://");
        } else if (s.length() > 1) {
            append = false;
        } else if (s.isEmpty()) {
            append = true;
        }
    }

    private void onPositive(View view) {
        String name = binding.name.getText().toString().trim();
        String text = binding.text.getText().toString().trim();
        if (isDeadUrl(text)) {
            Log.w(TAG, "muse_cfg_dead_url blocked type=" + type);
            Notify.show(R.string.muse_cfg_dead_url);
            return;
        }
        if (edit) {
            Config.find(url, type).url(text).update();
            // 长按编辑：原地改写之后、setConfig/load() 之前联动另一 type 的旧地址行；
            // 必须在改写之后调，冲突分支才能看到已改好的 (newUrl,type) 行；改写之前调是错的（会把正被编辑的行当旧地址行处理）
            // 注意：此处 url 仍是对话框打开时的原地址字段（改写只改 Config 对象的 url，不改本字段），text 为新地址
            Config.relinkUrl(url, text);
        }
        if (text.isEmpty()) Config.delete(url, type);
        if (name.isEmpty()) ((ConfigListener) requireActivity()).setConfig(Config.find(text, type));
        else ((ConfigListener) requireActivity()).setConfig(Config.find(text, name, type));
        dismiss();
    }

    // 死地址拦截（同 mobile 版）：栏内地址与打开时的原地址相同、且当前一条站／直播都没加载出来时
    // 确定键不再原样提交；wall（type 2）没有公开的“已加载”状态可查，不拦截
    private boolean isDeadUrl(String text) {
        if (TextUtils.isEmpty(text) || !text.equals(url)) return false;
        return switch (type) {
            case 0 -> VodConfig.get().getSites().isEmpty();
            case 1 -> LiveConfig.get().getLives().isEmpty();
            default -> false;
        };
    }

    private void onNegative(View view) {
        dismiss();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onServerEvent(ServerEvent event) {
        if (event.type() != ServerEvent.Type.SETTING) return;
        binding.name.setText(event.name());
        binding.text.setText(event.text());
        binding.text.setSelection(binding.text.getText().length());
    }

    @Override
    public void onStart() {
        super.onStart();
        setWidth(0.55f);
        EventBus.getDefault().register(this);
    }

    @Override
    public void onStop() {
        super.onStop();
        EventBus.getDefault().unregister(this);
    }

    private final ActivityResultLauncher<Intent> launcher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> FileChooser.getFileUri(result, this::setConfig, this::onFileOpenFailed));

    private void onFileOpenFailed() {
        // 物化失败要大声：对话框留在原地不 dismiss，提示用户换位置重选，并写日志
        Log.e(TAG, "muse_cfg_file open failed, dialog kept open");
        Notify.show(R.string.muse_cfg_file_open_retry);
    }

    private void setConfig(Uri uri) {
        if (!isAdded()) return;
        ((ConfigListener) requireActivity()).setConfig(Config.find(UrlUtil.toLocalUrl(uri), type));
        dismiss();
    }
}
