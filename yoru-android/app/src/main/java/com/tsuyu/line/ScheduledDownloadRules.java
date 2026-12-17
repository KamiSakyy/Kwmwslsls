package com.tsuyu.line;

final class ScheduledDownloadRules {
    private ScheduledDownloadRules() {}

    static boolean accepts(double number, int quality, double actualNumber, int actualQuality, boolean future) {
        return Double.isFinite(number) && number > 0 && Double.isFinite(actualNumber) && !future
                && Math.abs(actualNumber - number) <= 0.001 && (quality <= 0 || quality == QualityPlus.BEST || quality == actualQuality);
    }

    static boolean voiceAllowed(String wanted, String actual) {
        return wanted == null || wanted.isEmpty() || (!ApiRepository.voiceKey(wanted).isEmpty() && ApiRepository.voiceKey(wanted).equals(ApiRepository.voiceKey(actual)));
    }

    static boolean matches(double number, String voice, int quality, ApiRepository.DownloadOption option) {
        if (option == null || option.source == null || option.episode == null || (option.episode.future && !option.episode.hasContent())) return false;
        boolean future = option.episode.future && !option.episode.hasContent();
        if (!accepts(number, quality, option.episode.number, option.quality, future)) return false;
        if (!voiceAllowed(voice, option.voice == null || option.voice.isEmpty() ? option.episode.name : option.voice)) return false;
        String url = ApiRepository.safeUrl(option.episode.streams.get(option.quality));
        if (url.isEmpty()) {
            int fallbackQ = QualityPlus.bestAtOrBelow(option.episode.streams.keySet(), option.quality);
            if (fallbackQ > 0) url = ApiRepository.safeUrl(option.episode.streams.get(fallbackQ));
        }
        return !url.isEmpty() && VideoResolver.downloadable(url);
    }
}
