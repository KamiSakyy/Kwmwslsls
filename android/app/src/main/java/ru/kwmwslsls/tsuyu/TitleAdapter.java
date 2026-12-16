package ru.kwmwslsls.tsuyu;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import java.util.Locale;
import java.util.Objects;

public final class TitleAdapter extends ListAdapter<Title, TitleAdapter.Holder> {
    public interface Open { void open(Title title, View sharedPoster); }
    private final Open open;
    private final boolean continueWatching;

    public TitleAdapter(Open open, boolean continueWatching) {
        super(new DiffUtil.ItemCallback<Title>() {
            @Override public boolean areItemsTheSame(Title a, Title b) { return Objects.equals(a.stableKey(), b.stableKey()); }
            @Override public boolean areContentsTheSame(Title a, Title b) {
                return Objects.equals(a.title, b.title) && Objects.equals(a.poster, b.poster)
                        && Objects.equals(a.quality, b.quality) && Objects.equals(a.category, b.category)
                        && a.year == b.year && Double.compare(a.rating, b.rating) == 0;
            }
        });
        this.open = open;
        this.continueWatching = continueWatching;
    }

    @Override public Holder onCreateViewHolder(ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_title, parent, false));
    }

    @Override public void onBindViewHolder(Holder holder, int position) {
        Title title = getItem(position);
        Context context = holder.itemView.getContext();
        ImageView poster = holder.poster;
        poster.setTransitionName("poster:" + title.stableKey());
        ArtworkLoader.load(poster, title.poster);
        if (title.rating > 0) {
            holder.rating.setVisibility(View.VISIBLE);
            holder.rating.setText(String.format(Locale.US, "★ %.1f", title.rating));
        } else holder.rating.setVisibility(View.GONE);
        holder.type.setText(continueWatching ? "▶   ПРОДОЛЖИТЬ" : title.displayCategory().toUpperCase(Locale.ROOT));
        holder.title.setText(title.title);
        if (continueWatching) {
            int season = UserStore.progressSeason(context, title);
            int episode = UserStore.progressEpisode(context, title);
            holder.meta.setText(title.isSeries() ? "Сезон " + season + " · Серия " + episode : "Продолжить просмотр");
        } else holder.meta.setText(title.year > 0 ? title.year + (title.quality.trim().isEmpty() ? "" : " · " + title.quality) : title.quality);
        holder.itemView.setOnClickListener(v -> { Ui.tap(v); if (open != null) open.open(title, poster); });
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final ImageView poster;
        final TextView rating;
        final TextView type;
        final TextView title;
        final TextView meta;
        Holder(View itemView) {
            super(itemView);
            poster = itemView.findViewById(R.id.card_poster);
            rating = itemView.findViewById(R.id.card_rating);
            type = itemView.findViewById(R.id.card_type);
            title = itemView.findViewById(R.id.card_title);
            meta = itemView.findViewById(R.id.card_meta);
        }
    }
}
