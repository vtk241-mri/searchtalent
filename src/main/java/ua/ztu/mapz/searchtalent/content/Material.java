package ua.ztu.mapz.searchtalent.content;

import ua.ztu.mapz.searchtalent.moderation.AutoModerator;
import ua.ztu.mapz.searchtalent.moderation.ModerationStatus;
import ua.ztu.mapz.searchtalent.moderation.Moderated;
import ua.ztu.mapz.searchtalent.notifications.NotificationType;
import ua.ztu.mapz.searchtalent.notifications.Notifier;
import ua.ztu.mapz.searchtalent.profiles.User;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Абстрактний клас «Матеріал» (Лаб. 2, рис. 3). Реалізовано члени, потрібні процесу
 * «Публікація проєкту зі співавторами» (Лаб. 4, BPMN Лаб. 10); коментарі в Лаб. 11 не генерувалися.
 */
public abstract class Material implements Moderated {
    /** Матеріал "1" *-- "0..4" ЗапрошенняСпівавтора. */
    public static final int MAX_CO_AUTHORS = 4;

    private final String id;
    private final User author;          // Користувач "0..1" -- "0..*" Матеріал : створює
    private final Clock clock;
    protected String title;
    protected String slug;
    protected PublicationStatus status = PublicationStatus.DRAFT;
    protected ModerationStatus moderationStatus = ModerationStatus.APPROVED;
    protected String moderationNote;
    protected boolean publishAfterConfirmations;
    protected Instant followersNotifiedAt;
    private final List<CoAuthorInvitation> invitations = new ArrayList<>();

    protected Material(String id, User author, String title, Clock clock) {
        this.id = Objects.requireNonNull(id, "id");
        this.author = Objects.requireNonNull(author, "автор");
        this.clock = Objects.requireNonNull(clock, "годинник");
        if (title == null || title.isBlank()) throw new IllegalArgumentException("Назва обов'язкова");
        this.title = title.trim();
        this.slug = this.title.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "-").replaceAll("(^-|-$)", "");
    }

    /** опублікувати(): чернетка → опубліковано. */
    public void publish() {
        if (status == PublicationStatus.PUBLISHED) throw new IllegalStateException("Матеріал уже опубліковано");
        if (moderationStatus == ModerationStatus.REMOVED) throw new IllegalStateException("Матеріал приховано модерацією");
        status = PublicationStatus.PUBLISHED;
    }

    /** запроситиСпівавтора(к): створює запрошення зі статусом pending; не більше 4, без автора й повторів. */
    public CoAuthorInvitation inviteCoAuthor(User coAuthor) {
        Objects.requireNonNull(coAuthor, "співавтор");
        if (coAuthor == author) throw new IllegalArgumentException("Автор не може бути власним співавтором");
        if (invitations.stream().anyMatch(i -> i.getCoAuthor() == coAuthor)) {
            throw new IllegalArgumentException("Співавтора вже запрошено");
        }
        if (invitations.size() >= MAX_CO_AUTHORS) {
            throw new IllegalStateException("Не більше " + MAX_CO_AUTHORS + " співавторів");
        }
        CoAuthorInvitation inv = new CoAuthorInvitation(this, coAuthor, invitations.size() + 1, now());
        invitations.add(inv);
        return inv;
    }

    /** BPMN «Відкликати запрошення без відповіді»: запрошення в статусі pending видаляється. */
    public void revokeInvitation(CoAuthorInvitation inv) {
        if (inv.getStatus() != InvitationStatus.PENDING) throw new IllegalStateException("Відкликати можна лише pending");
        invitations.remove(inv);
    }

    /** перевіритиАвтомодерацією(): причина позначення або порожньо. */
    protected Optional<String> checkAutoModeration(AutoModerator moderator) {
        return moderator.screen(title + "\n" + textForModeration());
    }

    /** сповіститиПідписників(): сповіщення «новий матеріал» кожному підписнику автора. */
    protected void notifyFollowers(Notifier notifier) {
        for (User follower : author.getFollowers()) {
            notifier.notify(follower.getId(), NotificationType.NEW_CONTENT, id);
        }
        followersNotifiedAt = now();
    }

    /** отриматиПосилання() */
    public abstract String getLink();

    protected abstract String textForModeration();

    // ---------- Модерований ----------

    @Override public String ownerId() { return author.getId(); }

    @Override
    public void applyDecision(ModerationStatus decision, String note) {
        this.moderationStatus = Objects.requireNonNull(decision);
        this.moderationNote = note;
    }

    @Override public ModerationStatus getModerationStatus() { return moderationStatus; }

    // ---------- запити ----------

    Instant now() { return clock.instant(); }

    public boolean hasPendingInvitations() {
        return invitations.stream().anyMatch(i -> i.getStatus() == InvitationStatus.PENDING);
    }

    public List<User> getAcceptedCoAuthors() {
        return invitations.stream().filter(i -> i.getStatus() == InvitationStatus.ACCEPTED)
                .map(CoAuthorInvitation::getCoAuthor).toList();
    }

    public String getId() { return id; }
    public User getAuthor() { return author; }
    public String getTitle() { return title; }
    public String getSlug() { return slug; }
    public PublicationStatus getStatus() { return status; }
    public String getModerationNote() { return moderationNote; }
    public boolean isPublishAfterConfirmations() { return publishAfterConfirmations; }
    public void setPublishAfterConfirmations(boolean value) { this.publishAfterConfirmations = value; }
    public Instant getFollowersNotifiedAt() { return followersNotifiedAt; }
    public List<CoAuthorInvitation> getInvitations() { return Collections.unmodifiableList(invitations); }
}
