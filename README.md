# Лабораторная работа 5. CI/CD (GitHub Actions, Testcontainers, PostgreSQL, Spring Boot)

[![CI](https://github.com/kiryshaboshki/Laba2_backend_pet_clinic/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/kiryshaboshki/Laba2_backend_pet_clinic/actions/workflows/ci.yml)

**ФИО:** Данилов Кирилл  
**Группа:** Б9124-02.03.01мо  
**Предметная область:** Ветеринарная клиника (Pet Clinic)

---

## 1. Стек технологий

* **Язык:** Java 21
* **Фреймворк:** Spring Boot 3.3.5 + Spring Security (stateless HTTP Basic, BCrypt)
* **СУБД:** PostgreSQL 18 (в Docker-контейнере и в Testcontainers для тестов)
* **Доступ к данным:** Spring Data JPA + Hibernate ORM 6.5.3
* **Миграции БД:** Flyway (`flyway-core`, `flyway-database-postgresql`)
* **Контейнеризация и CI/CD:** Docker Compose (`postgres:18-alpine`), Testcontainers, GitHub Actions
* **Тестирование:** JUnit Jupiter (JUnit 5), Spring Boot Test (`@SpringBootTest`, `MockMvc`)
* **Сборщик:** Maven Wrapper (`./mvnw`, Maven 3.9+)

---

## 2. Архитектура и управление схемой БД

Создание и изменение схемы базы данных выполняется **строго через SQL-миграции Flyway**.
Автоматическое создание или изменение схемы через Hibernate отключено (`spring.jpa.hibernate.ddl-auto=validate`).

### Версии схемы (Flyway):
1. **`V1__create_tables.sql`** — создание базовых таблиц `pets` и `appointments`.
2. **`V2__add_notes_to_appointments.sql`** — добавление колонки заметок врача (`notes TEXT`).
3. **`V3__add_users_and_pet_owner.sql`** — добавление таблицы `users` (`id`, уникальный `username`, `password`, `role`) и связи владельца `owner_id UUID REFERENCES users(id)` в таблице `pets` с сохранением ранее накопленных данных.

---

## 3. Ролевая модель и эндпоинты

### Аутентификация и регистрация (`/auth`)
* `POST /auth/register` — регистрация нового пользователя с ролью `USER` (логин 3–50 символов `[a-zA-Z0-9._-]`, пароль 4–100 символов). При дубликате возвращается `409 Conflict`.
* `GET /auth/me` — информация о текущем авторизованном пользователе.

### Доступ по ролям (`USER` и `ADMIN`)
* **`USER`:** видит и управляет только **своими** питомцами (`/pets/**`) и записями на приём (`/appointments/**`). Попытка доступа или изменения чужих ресурсов возвращает `403 Forbidden` без изменения данных.
* **`ADMIN`:** имеет полный доступ ко всем питомцам и записям, а также к операциям управления:
  * `POST /appointments/{id}/complete` — завершение приёма (только `ADMIN`).
  * `GET /admin/users` — список всех пользователей (только `ADMIN`).
  * `PATCH /admin/users/{id}/role` — изменение роли пользователя с защитой последнего администратора от снятия роли (только `ADMIN`).
* **`POST /pets/{id}/transfer`:** атомарная передача питомца другому существующему пользователю (`newOwnerUsername`) со сменой владельца и отменой его активных (`SCHEDULED`) приёмов.

### Начальный администратор
При первом запуске `AdminInitializer` проверяет наличие администратора в БД: если его нет, создаёт учётную запись из переменных окружения `APP_ADMIN_USERNAME` (по умолчанию `admin`) и `APP_ADMIN_PASSWORD` (если не задана — генерирует случайный пароль и выводит его в лог), а также привязывает бесхозных питомцев.

---

## 4. Многопоточность и целостность данных

* Сериализация записи к одному врачу (`AppointmentService`) предотвращает двойное бронирование одного временного интервала при конкурентных запросах.
* Синхронизация операций над питомцем (`PetService`) исключает гонки между `transferOwnership` и `PUT /pets/{id}`.
* Конкурентная регистрация одного логина корректно обрабатывает нарушение `UNIQUE` и возвращает `409 Conflict` проигравшим потокам.

---

## 5. Тестирование и CI/CD

* **Юнит-тесты бизнес-логики (57 тестов):** `UserServiceTest`, `PetServiceTest`, `AppointmentServiceTest` выполняются **без запуска Spring-контекста** с in-memory репозиториями.
* **Интеграционные тесты (12 тестов):** `DatabaseIntegrationTest` (4 теста) и `SecurityIntegrationTest` (8 тестов) выполняются на реальной **PostgreSQL 18** через **Testcontainers** (`postgres:18-alpine`) с автоматическим накатом Flyway-миграций `V1`–`V3`.
* **GitHub Actions (`.github/workflows/ci.yml`):** запускается при `push` и `pull_request` в ветку `main`:
  * кеширует зависимости Maven (`cache: 'maven'`);
  * выполняет компиляцию (`./mvnw -B test-compile`), юнит-тесты (`*ServiceTest`), интеграционные тесты (`*IntegrationTest`) и сборку исполняемого JAR (`./mvnw -B package -DskipTests`);
  * сохраняет отчёты тестов (`test-results`) при любом исходе (`if: always()`);
  * публикует собранный исполняемый JAR (`pet-clinic-jar`) при успешном прохождении всех проверок.

---

## 6. Требования к окружению и запуск приложения из JAR-файла

### Требования к окружению
* **Java:** JDK или JRE **21** (`java -version`).
* **СУБД:** **PostgreSQL 18** (либо **Docker** + **Docker Compose** для запуска контейнера из `docker-compose.yml`).
* **Сетевой порт:** свободный порт `8080` для HTTP-сервера и `5433` (при использовании `docker-compose.yml`) для PostgreSQL.
* **Переменные окружения** (опционально, значения по умолчанию настроены под локальный `docker-compose.yml`):
  * `SPRING_DATASOURCE_URL` (по умолчанию `jdbc:postgresql://localhost:5433/pet_clinic`)
  * `SPRING_DATASOURCE_USERNAME` (по умолчанию `pet_clinic`)
  * `SPRING_DATASOURCE_PASSWORD` (по умолчанию `pet_clinic`)
  * `APP_ADMIN_USERNAME` (по умолчанию `admin`)
  * `APP_ADMIN_PASSWORD` (при первом запуске задаёт пароль администратора; если не указан, генерируется случайный и выводится в лог)

### Шаг 1. Запуск PostgreSQL 18
```bash
docker compose up -d
```
БД доступна на `localhost:5433` (база `pet_clinic`).

### Шаг 2. Сборка или скачивание исполняемого JAR
Собрать локально с помощью Maven Wrapper:
```bash
./mvnw clean package -DskipTests
```
Исполняемый файл будет создан по пути `target/2_laba_pet_clinic-1.0-SNAPSHOT.jar` (также его можно скачать из артефактов успешного запуска CI — `pet-clinic-jar`).

### Шаг 3. Запуск приложения из JAR-файла
Linux / macOS / Git Bash:
```bash
APP_ADMIN_PASSWORD=admin123 java -jar target/2_laba_pet_clinic-1.0-SNAPSHOT.jar
```
Windows (PowerShell):
```powershell
$env:APP_ADMIN_PASSWORD="admin123"
java -jar target\2_laba_pet_clinic-1.0-SNAPSHOT.jar
```
После запуска сервис доступен на `http://localhost:8080`, а Flyway автоматически применяет миграции `V1`–`V3`.

### Шаг 4. Локальный запуск тестов и curl-сценариев
Запуск всех тестов (требуется запущенный Docker для Testcontainers):
```bash
./mvnw test
```
Проверка API на запущенном сервере:
```bash
bash requests.sh
```
