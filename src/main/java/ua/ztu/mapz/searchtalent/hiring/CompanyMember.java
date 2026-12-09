package ua.ztu.mapz.searchtalent.hiring;

import ua.ztu.mapz.searchtalent.content.InvitationStatus;
import ua.ztu.mapz.searchtalent.profiles.User;

import java.time.Instant;
import java.util.Objects;

/**
 * Клас «ЧленКомпанії» (Лаб. 2, рис. 4). Частина композиції «Компанія 1 *-- 1..25 ЧленКомпанії»:
 * створює лише {@link Company}. Асоціація «Користувач 1 -- 0..* ЧленКомпанії : членство».
 */
public class CompanyMember {
    private final Company company;
    private final User user;
    private final CompanyRole role;
    private InvitationStatus status;
    private Instant respondedAt;

    CompanyMember(Company company, User user, CompanyRole role, InvitationStatus status) {
        this.company = Objects.requireNonNull(company);
        this.user = Objects.requireNonNull(user, "користувач");
        this.role = Objects.requireNonNull(role, "роль");
        this.status = status;
    }

    /** прийняти(): pending → accepted. */
    public void accept() { answer(InvitationStatus.ACCEPTED); }

    /** відхилити(): pending → declined; відхилене запрошення не входить до команди. */
    public void decline() { answer(InvitationStatus.DECLINED); }

    private void answer(InvitationStatus newStatus) {
        if (status != InvitationStatus.PENDING) throw new IllegalStateException("На запрошення вже відповіли");
        status = newStatus;
        respondedAt = company.now();
    }

    /** можеРедагуватиКомпанію(): прийнятий власник або адміністратор компанії. */
    public boolean canEditCompany() {
        return status == InvitationStatus.ACCEPTED && (role == CompanyRole.OWNER || role == CompanyRole.ADMIN);
    }

    public Company getCompany() { return company; }
    public User getUser() { return user; }
    public CompanyRole getRole() { return role; }
    public InvitationStatus getStatus() { return status; }
    public Instant getRespondedAt() { return respondedAt; }
}
