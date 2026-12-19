package com.fongmi.android.tv.ui.presenter;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.leanback.widget.Presenter;

import com.fongmi.android.tv.bean.Func;
import com.fongmi.android.tv.databinding.AdapterFuncBinding;

public class FuncPresenter extends Presenter {

    private final OnClickListener listener;

    public FuncPresenter(OnClickListener listener) {
        this.listener = listener;
    }

    public interface OnClickListener {
        void onItemClick(Func item);
    }

    @NonNull
    @Override
    public Presenter.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent) {
        // 沿父链放开裁切，否则焦点放大时边缘会被逐层切掉。
        for (ViewGroup group = parent; group != null; group = parentOf(group)) {
            group.setClipChildren(false);
            group.setClipToPadding(false);
        }
        return new ViewHolder(AdapterFuncBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    private static ViewGroup parentOf(ViewGroup group) {
        return group.getParent() instanceof ViewGroup ? (ViewGroup) group.getParent() : null;
    }

    @Override
    public void onBindViewHolder(@NonNull Presenter.ViewHolder viewHolder, Object object) {
        Func item = (Func) object;
        ViewHolder holder = (ViewHolder) viewHolder;
        holder.binding.text.setText(item.getText());
        holder.binding.icon.setImageResource(item.getDrawable());
        setOnClickListener(holder, view -> listener.onItemClick(item));
    }

    @Override
    public void onUnbindViewHolder(@NonNull Presenter.ViewHolder viewHolder) {
    }

    public static class ViewHolder extends Presenter.ViewHolder {

        private final AdapterFuncBinding binding;

        public ViewHolder(@NonNull AdapterFuncBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
            setFocusListener();
        }

        /**
         * A 级焦点：功能键数量少，可安全使用缩放。
         * 影片卡片等大批量元素不加缩放，避免老设备滚动掉帧。
         */
        private void setFocusListener() {
            binding.getRoot().setOnFocusChangeListener((v, hasFocus) -> {
                float scale = hasFocus ? 1.1f : 1f;
                v.animate().scaleX(scale).scaleY(scale).setDuration(150).start();
                v.setTranslationZ(hasFocus ? 10f : 0f);
            });
        }
    }
}