package com.kaede.portfoliobackend.service;

import com.kaede.portfoliobackend.entity.GuestbookCounter;
import com.kaede.portfoliobackend.entity.GuestbookMessage;
import com.kaede.portfoliobackend.entity.User;
import com.kaede.portfoliobackend.repository.GuestbookCounterRepository;
import com.kaede.portfoliobackend.repository.GuestbookMessageRepository;
import com.kaede.portfoliobackend.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@Transactional(readOnly = true)
public class GuestbookService {
    public static final int MAX_MESSAGE_LENGTH = 100;

    public record CreateMessageInput(String content) {}

    public record MessageView(
            Long id,
            Long userId,
            String username,
            String role,
            String avatarUrl,
            String content,
            LocalDateTime createdAt
    ) {}

    public record GuestbookSnapshot(long checkInCount, List<MessageView> messages) {}

    public record CheckInResult(long checkInCount) {}

    private final GuestbookCounterRepository counterRepository;
    private final GuestbookMessageRepository messageRepository;
    private final UserRepository userRepository;

    public GuestbookService(
            GuestbookCounterRepository counterRepository,
            GuestbookMessageRepository messageRepository,
            UserRepository userRepository
    ) {
        this.counterRepository = counterRepository;
        this.messageRepository = messageRepository;
        this.userRepository = userRepository;
    }

    public GuestbookSnapshot getSnapshot() {
        long count = counterRepository.findById(1L)
                .map(GuestbookCounter::getCheckInCount)
                .orElse(0L);
        List<MessageView> messages = messageRepository.findAllWithAuthors().stream()
                .map(GuestbookService::mapRow)
                .toList();
        return new GuestbookSnapshot(count, messages);
    }

    @Transactional
    public CheckInResult checkIn() {
        Long updated = counterRepository.incrementAndGetCheckInCount();
        return new CheckInResult(updated == null ? 0L : updated);
    }

    @Transactional
    public MessageView createMessage(String username, CreateMessageInput input) {
        User user = requireUser(username);
        String content = normalizeContent(input == null ? null : input.content());

        GuestbookMessage entity = new GuestbookMessage();
        entity.setUserId(user.getId());
        entity.setContent(content);
        entity.setCreatedAt(LocalDateTime.now());
        GuestbookMessage saved = messageRepository.save(entity);

        return new MessageView(
                saved.getId(),
                user.getId(),
                user.getUsername(),
                user.getRole(),
                user.getAvatarUrl() == null ? "" : user.getAvatarUrl(),
                saved.getContent(),
                saved.getCreatedAt()
        );
    }

    @Transactional
    public void deleteMessage(String username, Long id) {
        User user = requireUser(username);
        GuestbookMessage message = messageRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "留言不存在"));
        boolean isAuthor = Objects.equals(message.getUserId(), user.getId());
        boolean isAdmin = "ROLE_ADMIN".equals(user.getRole());
        if (!isAuthor && !isAdmin) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "你没有权限删除这条留言");
        }
        messageRepository.delete(message);
    }

    public static String normalizeContent(String raw) {
        String normalized = Objects.requireNonNullElse(raw, "")
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .trim();
        if (normalized.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "留言内容不能为空");
        }
        int length = normalized.codePointCount(0, normalized.length());
        if (length > MAX_MESSAGE_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "留言内容不能超过 " + MAX_MESSAGE_LENGTH + " 字");
        }
        return normalized;
    }

    private User requireUser(String username) {
        if (username == null || username.isBlank() || "anonymousUser".equals(username)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "请先登录后再留言");
        }
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "用户不存在"));
    }

    private static MessageView mapRow(Map<String, Object> row) {
        return new MessageView(
                toLong(row.get("id")),
                toLong(row.get("userId")),
                Objects.toString(row.get("username"), ""),
                Objects.toString(row.get("role"), "ROLE_USER"),
                row.get("avatarUrl") == null ? "" : row.get("avatarUrl").toString(),
                Objects.toString(row.get("content"), ""),
                toLocalDateTime(row.get("createdAt"))
        );
    }

    private static Long toLong(Object value) {
        if (value instanceof Number num) return num.longValue();
        return null;
    }

    private static LocalDateTime toLocalDateTime(Object value) {
        if (value instanceof LocalDateTime ldt) return ldt;
        if (value instanceof Timestamp ts) return ts.toLocalDateTime();
        return null;
    }
}
