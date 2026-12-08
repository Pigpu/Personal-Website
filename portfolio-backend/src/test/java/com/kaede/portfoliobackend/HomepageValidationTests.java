package com.kaede.portfoliobackend;

import com.kaede.portfoliobackend.repository.*;
import com.kaede.portfoliobackend.service.HomepageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HomepageValidationTests {
    private final HomepageInterestTagRepository interestTags = mock(HomepageInterestTagRepository.class);
    private final HomepageService service = new HomepageService(
            mock(HomepageTranslationRepository.class),
            mock(HomepageQuoteRepository.class),
            mock(HomepageListeningRepository.class),
            mock(HomepageCountdownRepository.class),
            interestTags
    );

    @ParameterizedTest
    @ValueSource(strings = {"2026-02-29", "2026-04-31", "2026-13-01", "2026-00-10", "2026-01-00", "26-01-01", "2026-1-01", "2026-01-01T00:00:00Z", "0000-01-01", "", "not a date"})
    void rejectsInvalidCountdownDates(String value) {
        assertThrows(ResponseStatusException.class, () -> service.saveCountdown(new HomepageService.CountdownInput("入学考", value)));
    }

    @Test void requiresCountdownNameAndDateWithoutWritingInvalidValues() {
        assertThrows(ResponseStatusException.class, () -> service.saveCountdown(null));
        assertThrows(ResponseStatusException.class, () -> service.saveCountdown(new HomepageService.CountdownInput(" \n ", "2026-11-01")));
        assertThrows(ResponseStatusException.class, () -> service.saveCountdown(new HomepageService.CountdownInput("a".repeat(121), "2026-11-01")));
        assertThrows(ResponseStatusException.class, () -> service.saveCountdown(new HomepageService.CountdownInput("入学考", null)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://bucket-1250000000.cos.ap-shanghai.myqcloud.com/music/track.mp3",
            "https://bucket-1250000000.cos.ap-tokyo.myqcloud.com/audio/song.flac?sign=abc123",
            "https://cdn.shimizukaede.top/bgm/demo.ogg",
            "/uploads/media/bgm.mp3"
    })
    void acceptsHttpsAndUploadedAudioLinks(String value) {
        assertEquals(value, HomepageService.normalizeSongUrl(value));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "javascript:alert(1)",
            "http://bucket-1250000000.cos.ap-shanghai.myqcloud.com/music/track.mp3",
            "https://user@bucket.cos.ap-shanghai.myqcloud.com/music/track.mp3",
            "https://bucket.cos.ap-shanghai.myqcloud.com:9999/music/track.mp3",
            "https://bucket.cos.ap-shanghai.myqcloud.com",
            "https://bucket.cos.ap-shanghai.myqcloud.com/",
            "/uploads/",
            "/uploads/../secret.mp3",
            "data:audio/mp3;base64,AAAA",
            ""
    })
    void rejectsUnsafeOrInvalidAudioLinks(String value) {
        assertThrows(ResponseStatusException.class, () -> HomepageService.normalizeSongUrl(value));
    }

    @Test void visibleSongRequiresArtistTitleAndLink() {
        assertThrows(ResponseStatusException.class, () -> service.saveListening(new HomepageService.ListeningInput("", "", "", true)));
    }

    @Test void requiresAllThreeLanguagesForProfileSave() {
        assertThrows(ResponseStatusException.class, () -> service.saveProfile(new HomepageService.ProfileInput(Map.of())));
    }

    @Test void rejectsBlankOrOversizedQuotesAndUnknownLanguages() {
        assertThrows(ResponseStatusException.class, () -> service.saveQuote(null, new HomepageService.QuoteInput("  ", "", null, true)));
        assertThrows(ResponseStatusException.class, () -> service.saveQuote(null, new HomepageService.QuoteInput("a".repeat(501), "", null, true)));
        assertThrows(ResponseStatusException.class, () -> service.saveQuote(null, new HomepageService.QuoteInput("hello", "", "fr", true)));
    }

    @Test void validatesInterestTagLabelsLengthLimitAndReorderInput() {
        assertThrows(ResponseStatusException.class, () -> service.saveInterestTag(null, null));
        assertThrows(ResponseStatusException.class, () -> service.saveInterestTag(null, new HomepageService.InterestTagInput("  ", "", " ", "desc", "", "")));
        assertThrows(ResponseStatusException.class, () -> service.saveInterestTag(null, new HomepageService.InterestTagInput("a".repeat(61), "", "", "", "", "")));
        assertThrows(ResponseStatusException.class, () -> service.saveInterestTag(null, new HomepageService.InterestTagInput("DTM", "", "", "a".repeat(2001), "", "")));
        when(interestTags.count()).thenReturn(20L);
        assertThrows(ResponseStatusException.class, () -> service.saveInterestTag(null, new HomepageService.InterestTagInput("DTM", "", "", "", "", "")));
        assertThrows(ResponseStatusException.class, () -> service.reorderInterestTags(null));
        assertThrows(ResponseStatusException.class, () -> service.reorderInterestTags(new HomepageService.InterestTagReorderInput(List.of())));
        assertThrows(ResponseStatusException.class, () -> service.reorderInterestTags(new HomepageService.InterestTagReorderInput(List.of(1L, 1L))));
    }

}
