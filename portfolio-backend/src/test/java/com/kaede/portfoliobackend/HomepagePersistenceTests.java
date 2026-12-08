package com.kaede.portfoliobackend;

import com.kaede.portfoliobackend.service.CosStorageService;
import com.kaede.portfoliobackend.service.HomepageService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Map;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;

// Uses the configured local PostgreSQL; every test rolls back its changes and disables live COS credentials.
@SpringBootTest(properties = {
        "spring.jpa.show-sql=false",
        "spring.jpa.properties.hibernate.format_sql=false",
        "cos.secret-id=",
        "cos.secret-key="
})
@Transactional
class HomepagePersistenceTests {
    @Autowired HomepageService service;
    @Autowired CosStorageService cosStorage;
    @Autowired EntityManager entityManager;

    @Test void liveCosIsDisabledInPersistenceTests() {
        assertFalse(cosStorage.isConfigured());
    }

    @Test void countdownIsSharedAndRepeatedUpdatesKeepOnlyTheCurrentRow() {
        for (int i = 0; i < 20; i++) {
            var saved = service.saveCountdown(new HomepageService.CountdownInput("  修士入学考 " + i + "  ", "2028-02-29"));
            assertEquals(1L, saved.getId());
            entityManager.flush();
            entityManager.clear();
        }
        Number count = (Number) entityManager.createNativeQuery("SELECT count(*) FROM homepage_countdown").getSingleResult();
        assertEquals(1L, count.longValue());
        var latest = service.getCountdown().orElseThrow();
        assertEquals("修士入学考 19", latest.getEvent());
        assertEquals(LocalDate.of(2028, 2, 29), latest.getTargetDate());
        // Past dates are still valid configurations; the browser displays zero remaining days.
        assertEquals(LocalDate.of(2020, 1, 1), service.saveCountdown(new HomepageService.CountdownInput("Past event", "2020-01-01")).getTargetDate());
    }

    @Test void anUnconfiguredCountdownHasNoInventedDefault() {
        entityManager.createNativeQuery("DELETE FROM homepage_countdown").executeUpdate();
        entityManager.clear();
        assertTrue(service.getCountdown().isEmpty());
    }

    @Test void databaseConstraintRejectsAnAdditionalCountdownIdentity() {
        assertThrows(PersistenceException.class, () -> entityManager.createNativeQuery("""
                INSERT INTO homepage_countdown (id, event, target_date)
                VALUES (2, 'Test event', DATE '2028-02-29')
                """).executeUpdate());
    }

    @Test void allThreeTranslationsAndLiteralCharactersSurviveDatabaseRoundTrip() {
        var zh = new HomepageService.TranslationInput("你好，我是Kaede", "你也可以叫我 Pigpu / P酱", "中文简介\n第二行", "", "test@example.test", "<b>plain text</b>", "Memento Mori", "记住你终有一死\n所以此刻全力以赴");
        var en = new HomepageService.TranslationInput("Hi, I'm Kaede", "Call me Pigpu or Sophie", "English intro", "Paragraph 2", "contact@example.test", "Additional note", "Memento Mori", "Remember, You Will Die.");
        var ja = new HomepageService.TranslationInput("こんにちは、\n清水かえでです", "Pigpuなどと呼んでください", "日本語の紹介", "", "test@example.test", "連絡先", "", "");
        service.saveProfile(new HomepageService.ProfileInput(Map.of("zh", zh, "en", en, "ja", ja)));
        entityManager.flush();
        entityManager.clear();
        var result = service.getContent().translations();
        assertEquals(3, result.size());
        assertEquals("你好，我是Kaede", result.get("zh").getGreeting());
        assertEquals("你也可以叫我 Pigpu / P酱", result.get("zh").getIntro());
        assertEquals(zh.desc1(), result.get("zh").getDesc1());
        assertEquals("", result.get("zh").getDesc2());
        assertEquals("test@example.test", result.get("zh").getContactPublic());
        assertEquals("<b>plain text</b>", result.get("zh").getContactProf());
        assertEquals("Memento Mori", result.get("zh").getWelcomeTitle());
        assertEquals("记住你终有一死\n所以此刻全力以赴", result.get("zh").getWelcomeSubtitle());
        assertEquals("Hi, I'm Kaede", result.get("en").getGreeting());
        assertEquals("Call me Pigpu or Sophie", result.get("en").getIntro());
        assertEquals(en.desc1(), result.get("en").getDesc1());
        assertEquals("Memento Mori", result.get("en").getWelcomeTitle());
        assertEquals("こんにちは、\n清水かえでです", result.get("ja").getGreeting());
        assertEquals(ja.desc1(), result.get("ja").getDesc1());
        assertEquals("", result.get("ja").getWelcomeTitle());
        assertEquals("", result.get("ja").getWelcomeSubtitle());
    }

    @Test void interestTagsSupportMultilingualCrudReorderAndDeletion() {
        entityManager.createNativeQuery("DELETE FROM homepage_interest_tags").executeUpdate();
        entityManager.clear();

        var first = service.saveInterestTag(null, new HomepageService.InterestTagInput(
                "音MAD / DTM", "OtoMAD & DTM", "音MAD・DTM",
                "喜欢做节奏切片和编曲。\n主要用 FL Studio 和 AE。",
                "Making rhythm remixes and electronic tracks.",
                "FL StudioやAEで制作しています。"
        ));
        var second = service.saveInterestTag(null, new HomepageService.InterestTagInput(
                "Persona 3", "Persona 3", "ペルソナ3",
                "深海蓝 UI 灵感来源。", "Inspiration for the P3R UI.", "UIデザインの原点。"
        ));
        entityManager.flush();
        entityManager.clear();

        var loaded = service.getContent().interestTags();
        assertEquals(2, loaded.size());
        assertEquals(first.getId(), loaded.get(0).getId());
        assertEquals("音MAD / DTM", loaded.get(0).getLabelZh());
        assertEquals("OtoMAD & DTM", loaded.get(0).getLabelEn());
        assertEquals("音MAD・DTM", loaded.get(0).getLabelJa());
        assertEquals("喜欢做节奏切片和编曲。\n主要用 FL Studio 和 AE。", loaded.get(0).getDescriptionZh());

        var updated = service.saveInterestTag(second.getId(), new HomepageService.InterestTagInput(
                "P3R", "Persona 3 Reload", "ペルソナ3 リロード",
                "Memento Mori", "Remember you will die.", "メメント・モリ"
        ));
        assertEquals(second.getSortOrder(), updated.getSortOrder());
        assertEquals("P3R", updated.getLabelZh());

        var reordered = service.reorderInterestTags(new HomepageService.InterestTagReorderInput(List.of(second.getId(), first.getId())));
        entityManager.flush();
        entityManager.clear();
        assertEquals(List.of(second.getId(), first.getId()), reordered.stream().map(t -> t.getId()).toList());

        service.deleteInterestTag(first.getId());
        entityManager.flush();
        entityManager.clear();
        var remaining = service.getInterestTags();
        assertEquals(1, remaining.size());
        assertEquals(second.getId(), remaining.get(0).getId());
    }

    @Test void quoteSelectionHonorsLanguageAndEnabledState() {
        service.saveQuote(null, new HomepageService.QuoteInput("test common quote", "", null, true));
        service.saveQuote(null, new HomepageService.QuoteInput("test Chinese quote", "", "zh", true));
        var disabled = service.saveQuote(null, new HomepageService.QuoteInput("test disabled quote", "", null, false));
        entityManager.flush();
        entityManager.clear();
        for (int i = 0; i < 20; i++) {
            var selected = service.randomQuote("en").orElseThrow();
            assertTrue(selected.isEnabled());
            assertTrue(selected.getLanguage() == null || selected.getLanguage().equals("en"));
            assertNotEquals(disabled.getId(), selected.getId());
        }
    }

    @Test void repeatedSongUpdatesOnlyKeepTheLatestSingleRow() {
        for (int i = 0; i < 20; i++) {
            var saved = service.saveListening(new HomepageService.ListeningInput(
                    "Test artist " + i, "Test song " + i, "https://bucket-1250000000.cos.ap-shanghai.myqcloud.com/bgm/track-" + i + ".mp3", true));
            assertEquals(1L, saved.getId());
            entityManager.flush();
            entityManager.clear();
        }
        Number count = (Number) entityManager.createNativeQuery("SELECT count(*) FROM homepage_listening").getSingleResult();
        assertEquals(1L, count.longValue());
        var latest = service.getContent().listening();
        assertEquals("Test artist 19", latest.getArtist());
        assertEquals("Test song 19", latest.getTitle());
        assertEquals("https://bucket-1250000000.cos.ap-shanghai.myqcloud.com/bgm/track-19.mp3", latest.getUrl());
    }

    @Test void hidingTheSongKeepsTheSameRowAndItsInformation() {
        service.saveListening(new HomepageService.ListeningInput("Test artist", "Test song", "https://bucket-1250000000.cos.ap-shanghai.myqcloud.com/bgm/song.mp3", true));
        service.saveListening(new HomepageService.ListeningInput("Test artist", "Test song", "https://bucket-1250000000.cos.ap-shanghai.myqcloud.com/bgm/song.mp3", false));
        entityManager.flush();
        entityManager.clear();
        assertNull(service.getContent().listening());
        assertEquals("Test song", service.getListening().getTitle());
        assertEquals(1L, service.getListening().getId());
        Number count = (Number) entityManager.createNativeQuery("SELECT count(*) FROM homepage_listening").getSingleResult();
        assertEquals(1L, count.longValue());
    }

    @Test void databaseConstraintRejectsAnAdditionalSongIdentity() {
        assertThrows(PersistenceException.class, () -> entityManager.createNativeQuery("""
                INSERT INTO homepage_listening (id, artist, title, url, enabled)
                VALUES (2, 'Test artist', 'Test song', '', false)
                """).executeUpdate());
    }
}
