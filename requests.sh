#!/usr/bin/env bash

BASE="http://localhost:8080"

RUN_RAND=$(( (RANDOM % 800) + 100 ))
R_MONTH=$(printf "%02d" $(( (RUN_RAND % 12) + 1 )))
R_DAY=$(printf "%02d" $(( (RUN_RAND % 28) + 1 )))
DATE_BASE="2027-${R_MONTH}-${R_DAY}"

T_1000="${DATE_BASE}T10:00:00"
T_1030="${DATE_BASE}T10:30:00"
T_1100="${DATE_BASE}T11:00:00"
T_1500="${DATE_BASE}T15:00:00"

ALICE="alice_${RUN_RAND}"
BOB="bob_${RUN_RAND}"
PASS="pass123"
ADMIN_AUTH="admin:admin123"

echo "=== 1. PING И ЗАЩИТА БЕЗ АВТОРИЗАЦИИ ==="

echo "Ожидается: 200 OK (/ping публичный)"
curl -s -i "$BASE/ping"
echo ""

echo "Ожидается: 401 Unauthorized (GET /pets без авторизации)"
curl -s -i "$BASE/pets"
echo ""

echo "=== 2. РЕГИСТРАЦИЯ ПОЛЬЗОВАТЕЛЕЙ ==="

echo "Регистрация Alice ($ALICE) — ожидается 201 Created:"
ALICE_RESP=$(curl -s -X POST "$BASE/auth/register" \
  -H "Content-Type: application/json" \
  -d "{\"username\":\"$ALICE\",\"password\":\"$PASS\"}")
echo "$ALICE_RESP"
ALICE_ID=$(echo "$ALICE_RESP" | grep -o '"id":"[^"]*' | head -n 1 | cut -d'"' -f4)

echo -e "\nРегистрация Bob ($BOB) — ожидается 201 Created:"
BOB_RESP=$(curl -s -X POST "$BASE/auth/register" \
  -H "Content-Type: application/json" \
  -d "{\"username\":\"$BOB\",\"password\":\"$PASS\"}")
echo "$BOB_RESP"

echo -e "\nОжидается: 409 Conflict (повторная регистрация Alice):"
curl -s -i -X POST "$BASE/auth/register" \
  -H "Content-Type: application/json" \
  -d "{\"username\":\"$ALICE\",\"password\":\"$PASS\"}"
echo ""

echo -e "\nОжидается: 400 Bad Request (регистрация с двоеточием):"
curl -s -i -X POST "$BASE/auth/register" \
  -H "Content-Type: application/json" \
  -d '{"username":"bad:user","password":"pass123"}'
echo ""

echo "Текущий профиль Alice (GET /auth/me):"
curl -s -u "$ALICE:$PASS" "$BASE/auth/me"
echo -e "\n"

echo "=== 3. СОЗДАНИЕ ПИТОМЦЕВ И ИЗОЛЯЦИЯ ДАННЫХ ==="

echo "Alice создает кошку Barsik:"
BARSIK_RESP=$(curl -s -u "$ALICE:$PASS" -X POST "$BASE/pets" \
  -H "Content-Type: application/json" \
  -d '{"name":"Barsik","type":"CAT","ownerName":"Alice","vaccinated":true}')
echo "$BARSIK_RESP"
BARSIK_ID=$(echo "$BARSIK_RESP" | grep -o '"id":"[^"]*' | head -n 1 | cut -d'"' -f4)

echo -e "\nBob создает собаку Rex:"
REX_RESP=$(curl -s -u "$BOB:$PASS" -X POST "$BASE/pets" \
  -H "Content-Type: application/json" \
  -d '{"name":"Rex","type":"DOG","ownerName":"Bob","vaccinated":true}')
echo "$REX_RESP"
REX_ID=$(echo "$REX_RESP" | grep -o '"id":"[^"]*' | head -n 1 | cut -d'"' -f4)

echo -e "\nСписок питомцев Alice (должен видеть только Barsik):"
curl -s -u "$ALICE:$PASS" "$BASE/pets"
echo -e "\n"

echo "Ожидается: 403 Forbidden (Bob пытается посмотреть питомца Alice):"
curl -s -i -u "$BOB:$PASS" "$BASE/pets/$BARSIK_ID"
echo ""

echo "Ожидается: 403 Forbidden (Bob пытается изменить питомца Alice):"
curl -s -i -u "$BOB:$PASS" -X PUT "$BASE/pets/$BARSIK_ID" \
  -H "Content-Type: application/json" \
  -d '{"name":"Hacked","type":"CAT","ownerName":"Bob","vaccinated":false}'
echo ""

echo "Ожидается: 403 Forbidden (Bob пытается удалить питомца Alice):"
curl -s -i -u "$BOB:$PASS" -X DELETE "$BASE/pets/$BARSIK_ID"
echo ""

echo "=== 4. ПРИЁМЫ, ПОЛНОМОЧИЯ USER И ADMIN ==="

echo "Ожидается: 403 Forbidden (Bob пытается записать чужого питомца Barsik):"
curl -s -i -u "$BOB:$PASS" -X POST "$BASE/appointments" \
  -H "Content-Type: application/json" \
  -d "{\"petId\":\"$BARSIK_ID\",\"vetName\":\"Dr.House\",\"dateTime\":\"$T_1000\",\"durationMinutes\":30}"
echo ""

echo "Alice записывает Barsik к Dr.House — ожидается 201 Created:"
APPT1_RESP=$(curl -s -u "$ALICE:$PASS" -X POST "$BASE/appointments" \
  -H "Content-Type: application/json" \
  -d "{\"petId\":\"$BARSIK_ID\",\"vetName\":\"Dr.House\",\"dateTime\":\"$T_1000\",\"durationMinutes\":60,\"notes\":\"Checkup\"}")
echo "$APPT1_RESP"
APPT1_ID=$(echo "$APPT1_RESP" | grep -o '"id":"[^"]*' | head -n 1 | cut -d'"' -f4)

echo -e "\nОжидается: 409 Conflict (пересечение интервала у Dr.House для Rex):"
curl -s -i -u "$BOB:$PASS" -X POST "$BASE/appointments" \
  -H "Content-Type: application/json" \
  -d "{\"petId\":\"$REX_ID\",\"vetName\":\"Dr.House\",\"dateTime\":\"$T_1030\",\"durationMinutes\":30}"
echo ""

echo "Ожидается: 403 Forbidden (обычный пользователь Alice пытается завершить приём):"
curl -s -i -u "$ALICE:$PASS" -X POST "$BASE/appointments/$APPT1_ID/complete"
echo ""

echo "Ожидается: 403 Forbidden (обычный пользователь Alice пытается посмотреть список пользователей):"
curl -s -i -u "$ALICE:$PASS" "$BASE/admin/users"
echo ""

echo "Администратор завершает приём (POST /appointments/{id}/complete) — ожидается 200 OK:"
curl -s -u "$ADMIN_AUTH" -X POST "$BASE/appointments/$APPT1_ID/complete"
echo -e "\n"

echo "Администратор просматривает всех пользователей (GET /admin/users):"
curl -s -u "$ADMIN_AUTH" "$BASE/admin/users"
echo -e "\n"

echo "Администратор просматривает все приёмы с данными питомцев (GET /appointments/detailed):"
curl -s -u "$ADMIN_AUTH" "$BASE/appointments/detailed"
echo -e "\n"

echo "=== 5. ПЕРЕДАЧА ПРАВ ВЛАДЕНИЯ И ОТКАТ ТРАНЗАКЦИИ ==="

echo "Bob записывает Rex на приём:"
APPT2_RESP=$(curl -s -u "$BOB:$PASS" -X POST "$BASE/appointments" \
  -H "Content-Type: application/json" \
  -d "{\"petId\":\"$REX_ID\",\"vetName\":\"Dr.Watson\",\"dateTime\":\"$T_1500\",\"durationMinutes\":30}")
echo "$APPT2_RESP"

echo -e "\nОжидается: 404 Not Found (передача несуществующему пользователю):"
curl -s -i -u "$BOB:$PASS" -X POST "$BASE/pets/$REX_ID/transfer" \
  -H "Content-Type: application/json" \
  -d '{"newOwnerUsername":"non_existent_user"}'
echo ""

echo "Передача Rex от Bob к Alice — ожидается 200 OK:"
curl -s -u "$BOB:$PASS" -X POST "$BASE/pets/$REX_ID/transfer" \
  -H "Content-Type: application/json" \
  -d "{\"newOwnerUsername\":\"$ALICE\"}"
echo -e "\n"

echo "Теперь Alice имеет доступ к Rex (ожидается 200 OK):"
curl -s -u "$ALICE:$PASS" "$BASE/pets/$REX_ID"
echo -e "\n"

echo "Bob больше не имеет доступа к Rex (ожидается 403 Forbidden):"
curl -s -i -u "$BOB:$PASS" "$BASE/pets/$REX_ID"
echo ""

echo "=== 6. АДМИНИСТРАТОР ИЗМЕНЯЕТ РОЛЬ ПОЛЬЗОВАТЕЛЯ ==="

echo "Повышаем Alice до ADMIN:"
curl -s -u "$ADMIN_AUTH" -X PATCH "$BASE/admin/users/$ALICE_ID/role" \
  -H "Content-Type: application/json" \
  -d '{"role":"ADMIN"}'
echo -e "\n"
