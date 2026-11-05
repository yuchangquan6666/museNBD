package com.muse.android.NBD.ui.presenter;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.leanback.widget.Presenter;

import com.muse.android.NBD.Product;
import com.muse.android.NBD.bean.Style;
import com.muse.android.NBD.bean.Vod;
import com.muse.android.NBD.databinding.AdapterVodListBinding;
import com.muse.android.NBD.databinding.AdapterVodOvalBinding;
import com.muse.android.NBD.databinding.AdapterVodRectBinding;
import com.muse.android.NBD.ui.base.BaseVodHolder;
import com.muse.android.NBD.ui.base.ViewType;
import com.muse.android.NBD.ui.holder.VodListHolder;
import com.muse.android.NBD.ui.holder.VodOvalHolder;
import com.muse.android.NBD.ui.holder.VodRectHolder;

import java.util.Arrays;

public class VodPresenter extends Presenter {

    private final OnClickListener listener;
    private final Style style;
    private final int[] size;

    public VodPresenter(OnClickListener listener) {
        this(listener, Style.rect());
    }

    public VodPresenter(OnClickListener listener, Style style) {
        this.listener = listener;
        this.style = style;
        this.size = Product.getSpec(style);
    }

    public boolean matches(Style style) {
        return this.style.equals(style) && Arrays.equals(size, Product.getSpec(style));
    }

    public interface OnClickListener {

        void onItemClick(Vod item);

        boolean onLongClick(Vod item);
    }

    @NonNull
    @Override
    public Presenter.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent) {
        return switch (style.getViewType()) {
            case ViewType.LIST -> new VodListHolder(AdapterVodListBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false), listener);
            case ViewType.OVAL -> new VodOvalHolder(AdapterVodOvalBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false), listener).size(size);
            default -> new VodRectHolder(AdapterVodRectBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false), listener).size(size);
        };
    }

    @Override
    public void onBindViewHolder(@NonNull Presenter.ViewHolder viewHolder, Object object) {
        ((BaseVodHolder) viewHolder).initView((Vod) object);
    }

    @Override
    public void onUnbindViewHolder(@NonNull Presenter.ViewHolder viewHolder) {
        ((BaseVodHolder) viewHolder).unbind();
    }
}
