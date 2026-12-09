# SearchTalent — модуль «Найм»: код, згенерований з моделей

Лабораторна робота №11 з дисципліни «Моделювання та аналіз програмного забезпечення» (Мосійчук Р. І., ВТк-24-1).
Моделі попередніх робіт (Лаб. 2–10) — джерело істини; з них за правилами `AGENTS.md` ШІ-агент згенерував Java-код,
тести, модель розгортання й конвеєр CI/CD.

## Склад репозиторію

| Шлях | Зміст | Лаб. |
|---|---|---|
| `models/` | Діаграми класів, перелічення, діаграма діяльності, діаграми станів (PlantUML), Z-специфікація, Alloy-моделі, C4-діаграми, ADR-001, BPMN, тест-кейси | 2–10 |
| `models/diagrams/` | Ті самі діаграми у SVG | 2–10 |
| `AGENTS.md` | Правила для ШІ-агента: джерела істини, відображення моделей у код, перевірки перед комітом | 11 |
| `src/main/java/ua/ztu/mapz/searchtalent/` | Пакети-модулі `hiring`, `content`, `profiles`, `moderation`, `notifications`, `shared`; `app` — HTTP-застосунок і журнал переходів | 11 |
| `src/test/java/…` | ТК-01–ТК-26, С-01–С-06, 23 приховані шляхи, інваріанти, залежності модулів, димовий тест HTTP (JUnit 5) | 10–11 |
| `Dockerfile`, `docker-compose.yml` | Модель цільового розгортання: застосунок + PostgreSQL | 9, 11 |
| `.gitlab-ci.yml`, `ci/*.ps1` | Конвеєр build → test → deploy для GitLab Runner на Windows без Docker | 11 |
| `docs/traceability.md` | Простежуваність «модель → код → тест» | 11 |
| `docs/ai_protocol.md` | Протокол використання ШІ: завдання агентові й знайдені дефекти | 11 |
| `docs/model_changes.md` | Розбіжності модель — код і пропозиції змін моделей | 11 |

## Моделі

**Діаграма класів пакета «Компанії та найм» (Лаб. 2)** — джерело пакета `hiring`:

![Діаграма класів](models/diagrams/Лаб2_діаграма_класів_найм.svg)

**Діаграма станів «Вакансія» з нумерацією переходів (Лаб. 5, Лаб. 10)** — джерело `Vacancy`, `VacancyState`, `VacancyEvent` і ТК-01–ТК-26:

![Діаграма станів](models/diagrams/Лаб10_діаграма_станів_нумерована.svg)

**BPMN-процес «Публікація проєкту зі співавторами» (Лаб. 10)** — джерело `ProjectPublicationProcess` і С-01–С-06:

![BPMN](models/diagrams/Лаб10_діаграма_BPMN.svg)

**Діаграма модулів (Лаб. 9)** — джерело пакетів і `ModuleDependenciesTest`:

![Діаграма модулів](models/diagrams/Лаб9_діаграма_модулів.svg)

**Діаграма розгортання (Лаб. 11):**

![Діаграма розгортання](docs/Лаб11_діаграма_розгортання.svg)

## Локальний запуск

Потрібні JDK 21 і Maven 3.9; Docker — лише для цільового розгортання за `docker-compose.yml`.

```bash
mvn verify                          # збирання й тести (звіт покриття: target/site/jacoco/index.html)
java -jar target/searchtalent.jar   # без бази даних: журнал у пам'яті, порт 8080
curl -X POST http://localhost:8080/vacancies/v1/PUBLISH
curl http://localhost:8080/vacancies/v1
docker compose up --build           # цільове розгортання: застосунок + PostgreSQL
```

JaCoCo у Windows не записує дані покриття, якщо шлях до проєкту містить кирилицю. У такому разі
запускайте `mvn verify` із теки з латинським шляхом.

## Конвеєр CI/CD

| Етап | Завдання | Скрипт | Що робить |
|---|---|---|---|
| build | `build` | `ci/build.ps1` | `mvn compile` |
| test | `test` | `ci/test.ps1` | `mvn verify`: звіт JUnit, покриття JaCoCo (`Line coverage: …%`), артефакт `searchtalent.jar` |
| deploy | `deploy_review` | `ci/deploy.ps1` | Запуск `searchtalent.jar` у фоні на порту 18080; димовий тест: `/health`, T2 PUBLISH → OPEN, прихований шлях RESTORE → 409, журнал переходів |

Docker не потрібен. Завдання виконує GitLab Runner для Windows з виконавцем shell (Windows PowerShell 5.1)
і тегом `windows-shell`. `ci/common.ps1` під час першого запуску завантажує портативні JDK 21 і Maven 3.9.9
в `C:\gitlab-runner\tools` (змінна `ST_TOOLS`), а далі бере їх звідти. Без змінної `DB_URL` журнал переходів
зберігається в пам'яті. Якщо задати `DB_URL`, `DB_USER` і `DB_PASSWORD` у змінних CI/CD, застосунок пише журнал у PostgreSQL.

### Налаштування runner-а

1. Завантажте [`gitlab-runner-windows-amd64.exe`](https://gitlab-runner-downloads.s3.amazonaws.com/latest/binaries/gitlab-runner-windows-amd64.exe)
   і збережіть як `C:\gitlab-runner\gitlab-runner.exe`. Git for Windows має бути в `PATH`.
2. У проєкті відкрийте **Settings → CI/CD → Runners → New project runner**, укажіть тег `windows-shell`
   і створіть runner. GitLab покаже токен `glrt-…`; не записуйте його в репозиторій.
3. Зареєструйте й запустіть runner (теки збирання — з латинським шляхом):

```powershell
cd C:\gitlab-runner
.\gitlab-runner.exe register --non-interactive --url https://git.ztu.edu.ua --token <токен glrt-…> `
    --executor shell --shell powershell --builds-dir C:\gitlab-runner\builds --cache-dir C:\gitlab-runner\cache
.\gitlab-runner.exe run
```

`gitlab-runner.exe run` працює, поки відкрите вікно, і прав адміністратора не потребує.
