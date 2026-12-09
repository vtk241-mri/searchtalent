# Простежуваність «модель → код → тест» (Лаб. 11)

Кореневий пакет коду — `ua.ztu.mapz.searchtalent`; нижче пакети вказано без нього.

| № | Елемент моделі | Джерело | Елемент коду | Тест |
|---|---|---|---|---|
| 1 | Клас `Компанія` (slug, назва, тип, верифікованоО, методВерифікації) | Лаб. 2, рис. 4 | `hiring.Company` | `HiringInvariantsTest` |
| 2 | `Компанія.запроситиУчасника(к, роль)`, композиція `1 *-- 1..25 ЧленКомпанії` | Лаб. 2, рис. 4; Alloy Лаб. 8 | `Company.inviteMember`, `Company.MAX_TEAM`, `Company.team()` | Інв-6 |
| 3 | `Компанія.верифікуватиЗаДоменом(код): boolean` | Лаб. 2, рис. 4 | `Company.verifyByDomain` (+ `requestDomainVerification`, див. М2) | Інв-2, ТК-01–ТК-26 (верифікована компанія) |
| 4 | `Компанія.опублікуватиВакансію(в)` — створення вакансії, перехід T1 | Лаб. 2, Лаб. 5 | `Company.createVacancy(автор, назва, вид)` (розбіжність М2) | ТК-01, Інв-2 |
| 5 | `Компанія.додатиПроєкт(п)`, `Компанія 0..3 o-- 0..* Проєкт` | Лаб. 2, рис. 4 | `Company.addProject`, `Project.linkCompany`, `Project.MAX_COMPANIES` | Інв-7 |
| 6 | Клас `ЧленКомпанії`: `прийняти()`, `відхилити()`, `можеРедагуватиКомпанію()` | Лаб. 2, рис. 4 | `hiring.CompanyMember`: `accept`, `decline`, `canEditCompany` | Інв-6 |
| 7 | Клас `Вакансія` (назва, вид, оплатаВід/До, статус, дійснаДо) | Лаб. 2, рис. 4 | `hiring.Vacancy` | усі ТК |
| 8 | `Вакансія.перевіритиНаШахрайство(): boolean` | Лаб. 2, рис. 4 | `Vacancy.checkForFraud` (шаблони вимог «заплатіть / пишіть у месенджер», заперечення) | `fraudCheckOnlyDemands`, `fraudCheck`, `editAfterPublishIsScreened` |
| 9 | `Вакансія {static} закритиПрострочені(): int`; Z «ЗакритиПрострочені» | Лаб. 2; Лаб. 7 | `Vacancy.closeExpired(вакансії)` | ТК-08, ТК-15–ТК-17, ТК-23 |
| 10 | `Вакансія 0..* o-- 0..15 Навичка`, клас `Навичка` | Лаб. 2, рис. 4 | `Vacancy.addSkill`, `Vacancy.MAX_SKILLS`, `profiles.Skill` | Інв-7 |
| 11 | `ЗбереженийПошук 0..* -- 0..* Вакансія : надсилає`, `сформуватиПосилання()` | Лаб. 2, рис. 2, 4 | `profiles.SavedSearch.buildLink`, `Vacancy.matches(пошук)` (розбіжність М3) | `savedSearchMatches` |
| 12 | Клас `ВідгукНаВакансію`: `змінитиСтатус(новий)`, `відкликати()`; композиція `Вакансія 1 *-- 0..*` | Лаб. 2, рис. 4 | `hiring.VacancyApplication`: `changeStatus`, `withdraw`; створює лише `Vacancy.apply` | Інв-3, Інв-4 |
| 13 | `Користувач.відгукнутися(в, проєкти)`; Z «Відгукнутися» | Лаб. 2, рис. 2; Лаб. 7 | `Vacancy.apply(кандидат, лист, проєкти)` (розбіжність М3) | Інв-3–Інв-5 |
| 14 | Z «ВідгукнутисяПовна», тип ВІДПОВІДЬ | Лаб. 7 | `ApplyRejection`, `ApplicationRejectedException` | Інв-3–Інв-5 |
| 15 | Перелічення `РольУКомпанії`, `ВидВакансії`, `СтатусВакансії`, `СтатусВідгуку`, `СтатусЗапрошення`, `СтатусПублікації`, `СтатусМодерації`, `ТипСповіщення` | Лаб. 2, рис. 8 | `CompanyRole`, `VacancyKind`, `VacancyStatus`, `ApplicationStatus`, `content.InvitationStatus`, `content.PublicationStatus`, `moderation.ModerationStatus`, `notifications.NotificationType` | — |
| 16 | Сусідні класи `Користувач`, `Проєкт` | Лаб. 2, рис. 4 (без членів) | `profiles.User` (ідентифікатор, підписники), `content.Project` | С-01–С-06, Інв-4 |
| 17 | Інтерфейс `Модерований` (отриматиВласника, типОбʼєкта, застосуватиРішення); реалізації `Вакансія`, `Компанія`, `Матеріал` | Лаб. 2, рис. 6; ADR-001 | `moderation.Moderated`; `implements` у `Vacancy`, `Company`, `Material` | `moderatorApprovesVacancy`, С-03 |
| 18 | Стани вакансії (Чернетка, Відкрита, Закрита, Прострочена, Кошик, кінцевий) | Лаб. 5 | `VacancyState`, `Vacancy.getState()` | усі ТК |
| 19 | Переходи T2–T9 і внутрішній перехід I1 | Лаб. 5, нумерація Лаб. 10 | `publish`, `close`, `closeIfExpired`, `extend` (I1, T5, T6), `delete`, `restore`, `erase` | ТК-01–ТК-26 |
| 20 | Охоронна умова T2 `[вакансія заповнена]` = `довжина(простийТекст(опис)) ≥ 80 ∧ (вид ∉ {робота, стажування} ∨ оплата ≠ ∅)` | Лаб. 5, уточнено Лаб. 10, розд. 5 | `Vacancy.publish`, `plainTextLength`, `VacancyKind.requiresPay` | ТК-11–ТК-14, `plainTextIsHtmlWithoutTags` |
| 21 | Охоронні умови T4 `[дійснаДо ≤ зараз]` і T9 `[адміністратор ∨ видаленоО + 60 днів ≤ зараз]` | Лаб. 5, Лаб. 10, розд. 5 | `closeIfExpired`, `erase(byAdministrator)`, `TRASH_RETENTION` | ТК-15–ТК-20 |
| 22 | `entry / зберегтиКопію()`, `exit / видалитиКопію()` стану «Кошик» | Лаб. 5 | `TrashCopyStore.saveCopy/deleteCopy` у `delete`, `restore`, `erase` | ТК-01, ТК-02, ТК-18, ТК-19, ТК-24 |
| 23 | Псевдостан глибокої історії H* | Лаб. 5; Alloy Лаб. 8 | Поле `status` не змінюється в кошику (`deletedAt ≠ null`) | ТК-04, ТК-06, ТК-09 |
| 24 | Приховані шляхи таблиці «стан × подія» (23) | Лаб. 10, розд. 4.2 | `TransitionRejectedException`, `Vacancy.require` | `sneakPathIsRejected` (23), `sneakPathCount`, ТК-21–ТК-25 |
| 25 | Z «Вакансії»: `dom дійснаДо = {в | статус в ≠ чернетка}`; `термінДії = 60` | Лаб. 7 | `Vacancy.VALIDITY`, `publish`, `restore` | Інв-1, ТК-02 |
| 26 | Z «ОпублікуватиВакансію», «ЗакритиВакансію»: виконавець — член команди; неверифікована компанія ⇒ не схвалена | Лаб. 7 | `Vacancy.requireTeamMember`, `moderationStatus` у `publish` | Інв-2 |
| 27 | Alloy: у компанії є власник; членство один раз; відгук один на кандидата; кандидат не з команди; проєкти — власні | Лаб. 8 | `Company` (конструктор, `inviteMember`), `Vacancy.apply` | Інв-3, Інв-4, Інв-6 |
| 28 | Абстрактний клас `Матеріал`: `опублікувати()`, `запроситиСпівавтора(к)`, `перевіритиАвтомодерацією()`, `сповіститиПідписників()`; композиція `0..4 ЗапрошенняСпівавтора` | Лаб. 2, рис. 3 | `content.Material`: `publish`, `inviteCoAuthor`, `checkAutoModeration`, `notifyFollowers`, `MAX_CO_AUTHORS` | С-01–С-06 |
| 29 | Клас `ЗапрошенняСпівавтора`: `прийняти()`, `відхилити()` | Лаб. 2, рис. 3 | `content.CoAuthorInvitation` | С-02, С-05а, С-06 |
| 30 | BPMN-процес «Публікація проєкту зі співавторами»: шлюзи «Ліміт вичерпано?», «Дані коректні?», «Текст позначено?», «Є співавтори?», «Залишилися pending?», подієвий шлюз «відповідь / таймер 14 днів» | Лаб. 10 (BPMN), Лаб. 4 | `content.ProjectPublicationProcess`: `submit`, `answer`, `expireUnanswered`; `shared.RateLimiter`; `moderation.AutoModerator` | С-01–С-06, С-05а |
| 31 | Модулі «Найм», «Контент», «Профілі», «Модерація», «Сповіщення», «Спільне» і дозволені залежності між ними | Лаб. 9, діаграма модулів; ADR-001 | Пакети `hiring`, `content`, `profiles`, `moderation`, `notifications`, `shared` | `ModuleDependenciesTest` |
| 32 | Контейнер «Серверний застосунок» | Лаб. 9, діаграма контейнерів | `app.SearchTalentApp`, `Dockerfile`, сервіс `app` | `SearchTalentAppTest`, `deploy_review` (CI) |
| 33 | Контейнер «База даних» (PostgreSQL), окрема схема модуля | Лаб. 9, діаграма контейнерів | `app.JdbcVacancyEventLog` (схема `hiring`), сервіс `db` у `docker-compose.yml` | Ручний запуск `docker compose up`; у конвеєрі без Docker не перевіряється (М7) |
