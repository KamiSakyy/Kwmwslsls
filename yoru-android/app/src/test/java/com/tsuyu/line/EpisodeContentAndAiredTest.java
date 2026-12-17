package com.tsuyu.line;

import org.junit.Assert;
import org.junit.Test;

public class EpisodeContentAndAiredTest {

    @Test
    public void testEpisodeHasContentStreams() {
        Anime.Episode ep = new Anime.Episode();
        ep.number = 5;
        Assert.assertFalse(ep.hasContent());

        ep.streams.put(720, "https://stream.host/ep5.m3u8");
        Assert.assertTrue(ep.hasContent());
    }

    @Test
    public void testEpisodeHasContentVariants() {
        Anime.Episode ep = new Anime.Episode();
        ep.number = 3;
        Assert.assertFalse(ep.hasContent());

        ep.variants.add(new Anime.Variant("AniLibria", "kodik", "https://kodik.info/seria/3"));
        Assert.assertTrue(ep.hasContent());
    }

    @Test
    public void testEpisodeHasContentResolverUrl() {
        Anime.Episode ep = new Anime.Episode();
        ep.number = 2;
        Assert.assertFalse(ep.hasContent());

        ep.resolverUrl = "https://kodik.info/seria/2";
        Assert.assertTrue(ep.hasContent());
    }

    @Test
    public void testEpisodeHasContentLazy() {
        Anime.Episode ep = new Anime.Episode();
        ep.number = 1;
        ep.lazy = "future";
        Assert.assertFalse(ep.hasContent());

        ep.lazy = "yoru";
        Assert.assertTrue(ep.hasContent());

        ep.lazy = "vost";
        Assert.assertTrue(ep.hasContent());
    }

    @Test
    public void testEpisodeIsPlayableOverridesStaleFutureFlag() {
        Anime.Episode ep = new Anime.Episode();
        ep.number = 12;
        ep.future = true; // Stale catalogue metadata marked it future
        Assert.assertFalse(ep.isPlayable());

        // But source already has streams/variants:
        ep.streams.put(1080, "https://stream.host/ep12.mp4");
        Assert.assertTrue(ep.hasContent());
        // isPlayable must return TRUE because content is ground truth
        Assert.assertTrue(ep.isPlayable());
    }

    @Test
    public void testAnimeDynamicAiredCalculation() {
        Anime a = new Anime();
        a.title = "Test Anime Ongoing";
        a.status = "ongoing";
        a.episodes = 24;
        a.episodesAired = 4; // Stale catalogue says 4

        // Add 6 episodes with content:
        for (int i = 1; i <= 6; i++) {
            Anime.Episode ep = new Anime.Episode();
            ep.number = i;
            ep.streams.put(720, "https://stream.host/ep" + i + ".m3u8");
            a.episodeList.add(ep);
        }

        // Add 2 future placeholder episodes without content:
        for (int i = 7; i <= 8; i++) {
            Anime.Episode ep = new Anime.Episode();
            ep.number = i;
            ep.future = true;
            ep.lazy = "future";
            a.episodeList.add(ep);
        }

        // aired() must dynamically reflect the 6 released episodes, not lagging 4
        Assert.assertEquals(6, a.aired());
        Assert.assertEquals(6, a.maxPlayableEpisode());
        Assert.assertEquals(6, Anime.maxPlayableEpisode(a.episodeList));
    }

    @Test
    public void testScheduledDownloadRulesWithFutureContent() {
        // Episode marked future by mistake, but content exists:
        Anime.Episode ep = new Anime.Episode();
        ep.number = 5;
        ep.future = true;
        ep.streams.put(720, "https://cdn.example.com/hls/5.m3u8");

        boolean futureEffective = ep.future && !ep.hasContent();
        Assert.assertFalse(futureEffective);
        Assert.assertTrue(ScheduledDownloadRules.accepts(5, 720, 5, 720, futureEffective));
    }

    @Test
    public void testFindExactEpisodeAndPlayableDetection() {
        Anime a = new Anime();
        for (int i = 1; i <= 11; i++) {
            Anime.Episode ep = new Anime.Episode();
            ep.number = i;
            ep.streams.put(720, "https://stream.host/ep" + i + ".mp4");
            a.episodeList.add(ep);
        }

        // Episode 12 is newly released with variants:
        Anime.Episode ep12 = new Anime.Episode();
        ep12.number = 12;
        ep12.future = true; // Was previously marked future
        ep12.variants.add(new Anime.Variant("AniLibria", "kodik", "https://kodik.info/seria/12"));
        a.episodeList.add(ep12);

        // findExactEpisode must return ep12, NOT fallback to ep11:
        Anime.Episode found12 = ApiRepository.findExactEpisode(a, 12);
        Assert.assertNotNull(found12);
        Assert.assertEquals(12.0, found12.number, 0.001);
        Assert.assertTrue(ApiRepository.hasPlayableEpisode(a, 12));

        // Requesting non-existent episode 13 must return null, never fallback:
        Anime.Episode found13 = ApiRepository.findExactEpisode(a, 13);
        Assert.assertNull(found13);
        Assert.assertFalse(ApiRepository.hasPlayableEpisode(a, 13));

        // Requesting null anime must return false/null safely:
        Assert.assertNull(ApiRepository.findExactEpisode(null, 1));
        Assert.assertFalse(ApiRepository.hasPlayableEpisode(null, 1));
    }

    @Test
    public void testSameEpisodePrecision() {
        Assert.assertTrue(ApiRepository.sameEpisode(12.0, 12));
        Assert.assertTrue(ApiRepository.sameEpisode(12.0001, 12.0));
        Assert.assertFalse(ApiRepository.sameEpisode(12.0, 11.0));
        Assert.assertFalse(ApiRepository.sameEpisode(12.5, 12.0));
    }
}
