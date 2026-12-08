package com.kaede.portfoliobackend.service;

import com.kaede.portfoliobackend.entity.*;
import com.kaede.portfoliobackend.repository.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;

@Service
@Transactional(readOnly = true)
public class HomepageService {
    public record TranslationInput(
            String greeting,
            String intro,
            String desc1,
            String desc2,
            String contactPublic,
            String contactProf,
            String welcomeTitle,
            String welcomeSubtitle
    ) {}
    public record ProfileInput(Map<String, TranslationInput> translations) {}
    public record QuoteInput(String content, String source, String language, boolean enabled) {}
    public record ListeningInput(String artist, String title, String url, boolean enabled) {}
    public record CountdownInput(String event, String targetDate) {}
    public record InterestTagInput(
            String labelZh,
            String labelEn,
            String labelJa,
            String descriptionZh,
            String descriptionEn,
            String descriptionJa
    ) {}
    public record InterestTagReorderInput(List<Long> ids) {}
    public record HomepageContent(
            Map<String, HomepageTranslation> translations,
            HomepageListening listening,
            List<HomepageInterestTag> interestTags
    ) {}

    private static final Set<String> LANGUAGES = Set.of("zh", "en", "ja");
    private static final int MAX_INTEREST_TAGS = 20;
    private static final Pattern UNSAFE_URL_CHARS = Pattern.compile("[\\u0000-\\u001f\\u007f\\\\]");
    private static final long MAX_AUDIO_BYTES = 80L * 1024 * 1024;
    private static final Map<String, String> AUDIO_EXT_MIME = Map.of(
            ".mp3", "audio/mpeg",
            ".flac", "audio/flac",
            ".m4a", "audio/mp4",
            ".wav", "audio/wav",
            ".ogg", "audio/ogg",
            ".aac", "audio/aac",
            ".opus", "audio/opus",
            ".webm", "audio/webm"
    );
    private final HomepageTranslationRepository translations;
    private final HomepageQuoteRepository quotes;
    private final HomepageListeningRepository listening;
    private final HomepageCountdownRepository countdown;
    private final HomepageInterestTagRepository interestTags;
    private final CosStorageService cosStorage;

    public HomepageService(
            HomepageTranslationRepository translations,
            HomepageQuoteRepository quotes,
            HomepageListeningRepository listening,
            HomepageCountdownRepository countdown,
            HomepageInterestTagRepository interestTags
    ) {
        this(translations, quotes, listening, countdown, interestTags, null);
    }

    @Autowired
    public HomepageService(
            HomepageTranslationRepository translations,
            HomepageQuoteRepository quotes,
            HomepageListeningRepository listening,
            HomepageCountdownRepository countdown,
            HomepageInterestTagRepository interestTags,
            CosStorageService cosStorage
    ) {
        this.translations = translations;
        this.quotes = quotes;
        this.listening = listening;
        this.countdown = countdown;
        this.interestTags = interestTags;
        this.cosStorage = cosStorage;
    }

    public HomepageContent getContent() {
        Map<String, HomepageTranslation> result = new LinkedHashMap<>();
        translations.findAll().forEach(item -> result.put(item.getLanguage(), item));
        return new HomepageContent(
                result,
                listening.findById(1L).filter(HomepageListening::isEnabled).orElse(null),
                interestTags.findAllByOrderBySortOrderAscIdAsc()
        );
    }

    @Transactional
    public HomepageContent saveProfile(ProfileInput input) {
        if (input == null || input.translations() == null || !input.translations().keySet().equals(LANGUAGES)) {
            throw badRequest("请同时提交中、英、日三套简介与联系方式");
        }
        for (String language : List.of("zh", "en", "ja")) {
            TranslationInput value = input.translations().get(language);
            if (value == null) throw badRequest("语言内容不能为空");
            HomepageTranslation item = translations.findById(language).orElseGet(HomepageTranslation::new);
            item.setLanguage(language);
            item.setGreeting(text(value.greeting(), 200));
            item.setIntro(text(value.intro(), 500));
            item.setDesc1(text(value.desc1(), 5000));
            item.setDesc2(text(value.desc2(), 5000));
            item.setContactPublic(text(value.contactPublic(), 5000));
            item.setContactProf(text(value.contactProf(), 5000));
            item.setWelcomeTitle(text(value.welcomeTitle(), 200));
            item.setWelcomeSubtitle(text(value.welcomeSubtitle(), 500));
            translations.save(item);
        }
        return getContent();
    }

    public List<HomepageInterestTag> getInterestTags() {
        return interestTags.findAllByOrderBySortOrderAscIdAsc();
    }

    @Transactional
    public HomepageInterestTag saveInterestTag(Long id, InterestTagInput input) {
        if (input == null) throw badRequest("请填写兴趣标签内容");
        String labelZh = text(input.labelZh(), 60);
        String labelEn = text(input.labelEn(), 60);
        String labelJa = text(input.labelJa(), 60);
        if (labelZh.isBlank() && labelEn.isBlank() && labelJa.isBlank()) {
            throw badRequest("请至少填写一种语言的标签名称");
        }
        String descriptionZh = text(input.descriptionZh(), 2000);
        String descriptionEn = text(input.descriptionEn(), 2000);
        String descriptionJa = text(input.descriptionJa(), 2000);

        HomepageInterestTag item;
        if (id == null) {
            if (interestTags.count() >= MAX_INTEREST_TAGS) {
                throw badRequest("兴趣标签最多支持添加 " + MAX_INTEREST_TAGS + " 个");
            }
            item = new HomepageInterestTag();
            item.setSortOrder(interestTags.findMaxSortOrder() + 1);
        } else {
            item = interestTags.findById(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "兴趣标签不存在"));
        }
        item.setLabelZh(labelZh);
        item.setLabelEn(labelEn);
        item.setLabelJa(labelJa);
        item.setDescriptionZh(descriptionZh);
        item.setDescriptionEn(descriptionEn);
        item.setDescriptionJa(descriptionJa);
        return interestTags.save(item);
    }

    @Transactional
    public void deleteInterestTag(Long id) {
        HomepageInterestTag item = interestTags.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "兴趣标签不存在"));
        interestTags.delete(item);
    }

    @Transactional
    public List<HomepageInterestTag> reorderInterestTags(InterestTagReorderInput input) {
        if (input == null || input.ids() == null || input.ids().isEmpty()) {
            throw badRequest("请提供有效的标签排序列表");
        }
        List<HomepageInterestTag> existing = interestTags.findAllByOrderBySortOrderAscIdAsc();
        Map<Long, HomepageInterestTag> byId = new LinkedHashMap<>();
        for (HomepageInterestTag tag : existing) {
            byId.put(tag.getId(), tag);
        }
        List<Long> ordered = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (Long id : input.ids()) {
            if (id == null || !seen.add(id)) {
                throw badRequest("标签排序列表包含无效或重复的 ID");
            }
            if (!byId.containsKey(id)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "兴趣标签不存在：" + id);
            }
            ordered.add(id);
        }
        for (HomepageInterestTag tag : existing) {
            if (seen.add(tag.getId())) {
                ordered.add(tag.getId());
            }
        }
        List<HomepageInterestTag> toSave = new ArrayList<>(ordered.size());
        for (int i = 0; i < ordered.size(); i++) {
            HomepageInterestTag tag = byId.get(ordered.get(i));
            tag.setSortOrder(i);
            toSave.add(tag);
        }
        interestTags.saveAll(toSave);
        return interestTags.findAllByOrderBySortOrderAscIdAsc();
    }

    public Optional<HomepageQuote> randomQuote(String language) {
        requireLanguage(language);
        return quotes.findRandomForLanguage(language);
    }

    public List<HomepageQuote> getQuotes() { return quotes.findAllByOrderByIdDesc(); }

    @Transactional
    public HomepageQuote saveQuote(Long id, QuoteInput input) {
        if (input == null) throw badRequest("请填写语录内容");
        String content = text(input.content(), 500);
        if (content.isBlank()) throw badRequest("语录内容不能为空");
        String language = input.language();
        if (language != null) requireLanguage(language);
        HomepageQuote item = id == null ? new HomepageQuote() : quotes.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "语录不存在"));
        item.setContent(content);
        item.setSource(text(input.source(), 120));
        item.setLanguage(language);
        item.setEnabled(input.enabled());
        return quotes.save(item);
    }

    public HomepageListening getListening() { return listening.findById(1L).orElseGet(HomepageListening::new); }

    public Optional<HomepageCountdown> getCountdown() { return countdown.findById(1L); }

    @Transactional
    public HomepageCountdown saveCountdown(CountdownInput input) {
        if (input == null) throw badRequest("请填写倒计时事件和目标日期");
        String event = text(input.event(), 120);
        if (event.isBlank()) throw badRequest("事件名称不能为空");
        String date = input.targetDate();
        if (date == null || !date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            throw badRequest("请填写有效的目标日期（YYYY-MM-DD）");
        }
        LocalDate targetDate;
        try {
            targetDate = LocalDate.parse(date);
            if (targetDate.getYear() < 1) throw new DateTimeParseException("Invalid year", date, 0);
        } catch (DateTimeParseException exception) {
            throw badRequest("请填写有效的目标日期（YYYY-MM-DD）");
        }
        countdown.saveCurrent(event, targetDate);
        return getCountdown().orElseThrow();
    }

    public CosStorageService.UploadedObject uploadListeningAudio(MultipartFile file) {
        if (file == null || file.isEmpty()) throw badRequest("请选择要上传的音频文件");
        if (file.getSize() > MAX_AUDIO_BYTES) throw badRequest("音频文件大小不能超过 80MB");
        if (cosStorage == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "COS 存储服务未初始化");
        }
        String original = Objects.requireNonNullElse(file.getOriginalFilename(), "").toLowerCase(Locale.ROOT).trim();
        String ext = "";
        int dot = original.lastIndexOf('.');
        if (dot >= 0) ext = original.substring(dot);
        String contentType = AUDIO_EXT_MIME.get(ext);
        if (contentType == null) {
            String rawMime = Objects.requireNonNullElse(file.getContentType(), "").toLowerCase(Locale.ROOT).trim();
            if ("audio/mpeg".equals(rawMime) || "audio/mp3".equals(rawMime)) { ext = ".mp3"; contentType = "audio/mpeg"; }
            else if ("audio/flac".equals(rawMime)) { ext = ".flac"; contentType = "audio/flac"; }
            else if ("audio/mp4".equals(rawMime) || "audio/x-m4a".equals(rawMime)) { ext = ".m4a"; contentType = "audio/mp4"; }
            else if ("audio/wav".equals(rawMime) || "audio/x-wav".equals(rawMime)) { ext = ".wav"; contentType = "audio/wav"; }
            else if ("audio/ogg".equals(rawMime)) { ext = ".ogg"; contentType = "audio/ogg"; }
            else if ("audio/aac".equals(rawMime)) { ext = ".aac"; contentType = "audio/aac"; }
            else throw badRequest("仅支持 MP3 / FLAC / M4A / WAV / OGG / AAC 音频格式");
        }
        return cosStorage.uploadMultipartFile(file, "listening", ext, contentType);
    }

    @Transactional
    public HomepageListening saveListening(ListeningInput input) {
        if (input == null) throw badRequest("请填写歌曲信息");
        String artist = text(input.artist(), 120);
        String title = text(input.title(), 200);
        String url = text(input.url(), 2000);
        if (input.enabled() && (artist.isBlank() || title.isBlank() || url.isBlank())) {
            throw badRequest("显示最近在听时，请填写歌手、歌名和音频文件链接");
        }
        if (!url.isBlank()) url = normalizeSongUrl(url);
        String previousUrl = listening.findById(1L).map(HomepageListening::getUrl).orElse("");
        listening.saveCurrent(artist, title, url, input.enabled());
        HomepageListening saved = getListening();
        if (cosStorage != null && previousUrl != null && !previousUrl.isBlank() && !previousUrl.equals(url)) {
            cosStorage.deleteManagedUrlAfterCommit(previousUrl, "listening/");
        }
        return saved;
    }

    public static String normalizeSongUrl(String value) {
        String trimmed = Objects.requireNonNullElse(value, "").trim();
        if (trimmed.isEmpty() || UNSAFE_URL_CHARS.matcher(trimmed).find()) {
            throw badRequest("请填写有效的 HTTPS 音频文件链接（如腾讯云 COS 文件地址）");
        }
        if (trimmed.startsWith("/uploads/")) {
            if (trimmed.length() <= "/uploads/".length() || trimmed.contains("..") || trimmed.contains("//")) {
                throw badRequest("请填写有效的 HTTPS 音频文件链接（如腾讯云 COS 文件地址）");
            }
            return trimmed;
        }
        try {
            URI uri = URI.create(trimmed);
            String path = uri.getRawPath();
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || uri.getUserInfo() != null
                    || uri.getHost() == null || uri.getHost().isBlank()
                    || (uri.getPort() != -1 && uri.getPort() != 443)
                    || path == null || path.length() <= 1 || !path.startsWith("/")) {
                throw new IllegalArgumentException();
            }
            return trimmed;
        } catch (IllegalArgumentException exception) {
            throw badRequest("请填写有效的 HTTPS 音频文件链接（如腾讯云 COS 文件地址）");
        }
    }

    private static String text(String value, int maxLength) {
        String result = Objects.requireNonNullElse(value, "").trim();
        if (result.length() > maxLength) throw badRequest("内容超过长度限制：" + maxLength);
        return result;
    }
    private static void requireLanguage(String language) {
        if (language == null || !LANGUAGES.contains(language)) throw badRequest("仅支持 zh、en、ja");
    }
    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
