package com.tsuyu.line;

import org.junit.Assert;
import org.junit.Test;

// Tsuyu 1.22: защищает голосовой matching от регрессий. Именно эти функции
// решают, какая озвучка считается выбранной в плеере.
public class VoiceMatchTest {
    @Test
    public void testVoiceKeys() {
        Assert.assertEquals("anidub", ApiRepository.voiceKey("AniDUB"));
        Assert.assertEquals("animevost", ApiRepository.voiceKey("AnimeVost"));
        Assert.assertEquals("studio-band", ApiRepository.voiceKey("StudioBand"));
        Assert.assertEquals("shiza", ApiRepository.voiceKey("SHIZA Project"));
        Assert.assertEquals("anilibria", ApiRepository.voiceKey("AniLibria.TV"));
        Assert.assertEquals("sub:crunchyroll", ApiRepository.voiceKey("Субтитры · Crunchyroll"));
        Assert.assertEquals("dreamcast", ApiRepository.voiceKey("Dream Cast"));
        Assert.assertEquals("amazing-dubbing", ApiRepository.voiceKey("Amazing Dubbing"));
        Assert.assertEquals("jam", ApiRepository.voiceKey("JAM"));
        Assert.assertEquals("kubik-v-kube", ApiRepository.voiceKey("Кубик в Кубе"));
        Assert.assertEquals("dubbing", ApiRepository.voiceKey("Дубляж"));
        Assert.assertEquals("", ApiRepository.voiceKey("Вариант"));
        Assert.assertEquals("", ApiRepository.voiceKey(""));
        Assert.assertEquals("", ApiRepository.voiceKey(null));
    }

    @Test
    public void testVoiceMatches() {
        Assert.assertTrue(ApiRepository.voiceMatches("AniDUB", "AniDUB AniDUB Kodik"));
        Assert.assertTrue(ApiRepository.voiceMatches("AnimeVost", "AnimeVost AnimeVost · Kodik Kodik"));
        Assert.assertTrue(ApiRepository.voiceMatches("StudioBand", "StudioBand StudioBand · Aksor Aksor"));
        Assert.assertTrue(ApiRepository.voiceMatches("SHIZA Project", "SHIZA Project SHIZA Project Kodik"));
        Assert.assertTrue(ApiRepository.voiceMatches("Субтитры · Crunchyroll", "Субтитры · Crunchyroll Субтитры · Crunchyroll Kodik"));
        Assert.assertFalse(ApiRepository.voiceMatches("AniDUB", "AnimeVost AnimeVost Kodik"));
        Assert.assertTrue(ApiRepository.voiceMatches("", "AnimeVost"));
    }

    @Test
    public void testSourceId() {
        if (Src.u(0).isEmpty()) return; // Tsuyu 1.32: нативные источники на хост-JVM отсутствуют
        Assert.assertEquals("kodik", SourceEngine.sourceId("Kodik"));
        Assert.assertEquals("yummy", SourceEngine.sourceId("CVH"));
        Assert.assertEquals("kodik", SourceEngine.sourceId("anidub kodik anidub"));
        Assert.assertEquals("kodik", SourceEngine.sourceId("AnimeVost Kodik AnimeVost"));
        Assert.assertEquals("yoru", SourceEngine.sourceId(""));
        Assert.assertEquals("yoru", SourceEngine.sourceId(null));
    }

    @Test
    public void testVoiceTitles() {
        Assert.assertEquals("AniDUB", ApiRepository.voiceTitle("anidub"));
        Assert.assertEquals("AnimeVost", ApiRepository.voiceTitle("AnimeVost"));
        Assert.assertEquals("Субтитры · Crunchyroll", ApiRepository.voiceTitle("Субтитры Crunchyroll"));
        Assert.assertEquals("SHIZA Project", ApiRepository.voiceTitle("SHIZA"));
        Assert.assertEquals("AniDUB", ApiRepository.voiceTitle("Перевод 609"));
        Assert.assertEquals("AniDUB", ApiRepository.voiceTitle("перевод 609"));
        Assert.assertEquals("AniLibria.TV", ApiRepository.voiceTitle("Перевод 610"));
        Assert.assertEquals("SHIZA Project", ApiRepository.voiceTitle("Перевод 767"));
        Assert.assertEquals("AnimeVost", ApiRepository.voiceTitle("Перевод 923"));
        Assert.assertEquals("StudioBand", ApiRepository.voiceTitle("Перевод 643"));
        Assert.assertEquals("Озвучка", ApiRepository.voiceTitle("Перевод 105"));
        Assert.assertEquals("Озвучка", ApiRepository.voiceTitle("перевод 105"));
        Assert.assertEquals("Озвучка", ApiRepository.voiceTitle("Перевод"));
        Assert.assertEquals("StudioBand", ApiRepository.voiceTitle("Studio Band (перевод 105)"));
    }
}
