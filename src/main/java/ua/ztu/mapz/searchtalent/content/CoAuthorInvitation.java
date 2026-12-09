package ua.ztu.mapz.searchtalent.content;

import ua.ztu.mapz.searchtalent.profiles.User;

import java.time.Instant;
import java.util.Objects;

/**
 * Клас «ЗапрошенняСпівавтора» (Лаб. 2, рис. 3). Частина композиції «Матеріал 1 *-- 0..4»:
 * створює лише {@link Material#inviteCoAuthor(User)}.
 */
public class CoAuthorInvitation {
    private final Material material;
    private final User coAuthor;
    private final int position;
    private final Instant invitedAt;
    private InvitationStatus status = InvitationStatus.PENDING;
    private Instant respondedAt;

    CoAuthorInvitation(Material material, User coAuthor, int position, Instant invitedAt) {
        this.material = Objects.requireNonNull(material);
        this.coAuthor = Objects.requireNonNull(coAuthor);
        this.position = position;
        this.invitedAt = Objects.requireNonNull(invitedAt);
    }

    /** прийняти(): pending → accepted, фіксується датаВідповіді. */
    public void accept() { answer(InvitationStatus.ACCEPTED); }

    /** відхилити(): pending → declined, фіксується датаВідповіді. */
    public void decline() { answer(InvitationStatus.DECLINED); }

    private void answer(InvitationStatus newStatus) {
        if (status != InvitationStatus.PENDING) {
            throw new IllegalStateException("На запрошення вже відповіли");
        }
        if (!material.getInvitations().contains(this)) {
            throw new IllegalStateException("Запрошення відкликано: минуло 14 днів без відповіді");
        }
        status = newStatus;
        respondedAt = material.now();
    }

    public Material getMaterial() { return material; }
    public User getCoAuthor() { return coAuthor; }
    public int getPosition() { return position; }
    public Instant getInvitedAt() { return invitedAt; }
    public InvitationStatus getStatus() { return status; }
    public Instant getRespondedAt() { return respondedAt; }
}
