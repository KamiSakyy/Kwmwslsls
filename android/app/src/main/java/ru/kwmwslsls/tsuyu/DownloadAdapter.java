package ru.kwmwslsls.tsuyu;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.media3.common.C;
import androidx.media3.exoplayer.offline.Download;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.Objects;

public final class DownloadAdapter extends ListAdapter<Download, DownloadAdapter.Holder> {
    public interface Actions {
        void open(Download download);
        void toggle(Download download);
        void remove(Download download);
    }
    private final Actions actions;

    public DownloadAdapter(Actions actions) {
        super(new DiffUtil.ItemCallback<Download>() {
            @Override public boolean areItemsTheSame(Download a, Download b) { return Objects.equals(a.request.id, b.request.id); }
            @Override public boolean areContentsTheSame(Download a, Download b) {
                return a.state == b.state && a.stopReason == b.stopReason && a.getBytesDownloaded() == b.getBytesDownloaded()
                        && Float.compare(a.getPercentDownloaded(), b.getPercentDownloaded()) == 0;
            }
        });
        this.actions = actions;
    }

    @Override public Holder onCreateViewHolder(ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_download, parent, false));
    }

    @Override public void onBindViewHolder(Holder holder, int position) {
        Download download = getItem(position);
        holder.title.setText(DownloadCenter.savedTitle(download));
        int season = DownloadCenter.savedSeason(download);
        int episode = DownloadCenter.savedEpisode(download);
        holder.state.setText(DownloadCenter.formatState(download) + (episode > 0 ? " · S" + season + " E" + episode : ""));
        holder.size.setText(DownloadCenter.formatBytes(download.getBytesDownloaded()));
        holder.icon.setImageResource(download.state == Download.STATE_COMPLETED ? R.drawable.ic_heart : R.drawable.ic_download);
        float percent = download.getPercentDownloaded();
        boolean active = download.state == Download.STATE_DOWNLOADING || download.state == Download.STATE_QUEUED;
        holder.progress.setVisibility(active || download.state == Download.STATE_STOPPED ? View.VISIBLE : View.GONE);
        if (percent == C.PERCENTAGE_UNSET) holder.progress.setIndeterminate(active);
        else { holder.progress.setIndeterminate(false); holder.progress.setProgressCompat(Math.round(percent), true); }
        holder.open.setVisibility(download.state == Download.STATE_COMPLETED ? View.VISIBLE : View.GONE);
        holder.open.setOnClickListener(v -> { Ui.tap(v); actions.open(download); });
        holder.remove.setOnClickListener(v -> { Ui.tap(v); actions.remove(download); });
        boolean paused = download.state == Download.STATE_STOPPED || download.state == Download.STATE_FAILED;
        holder.pause.setVisibility(download.state == Download.STATE_COMPLETED || download.state == Download.STATE_REMOVING ? View.GONE : View.VISIBLE);
        holder.pause.setText(paused ? R.string.download_resume : R.string.download_pause);
        holder.pause.setOnClickListener(v -> { Ui.tap(v); actions.toggle(download); });
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final TextView title, state, size;
        final ImageView icon;
        final LinearProgressIndicator progress;
        final MaterialButton open, pause, remove;
        Holder(View view) {
            super(view);
            title = view.findViewById(R.id.download_title);
            state = view.findViewById(R.id.download_state);
            size = view.findViewById(R.id.download_size);
            icon = view.findViewById(R.id.download_icon);
            progress = view.findViewById(R.id.download_progress);
            open = view.findViewById(R.id.download_open);
            pause = view.findViewById(R.id.download_pause);
            remove = view.findViewById(R.id.download_remove);
        }
    }
}
