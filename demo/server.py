#!/usr/bin/env python3
"""
Демо-стенд (SUT) для локального запуска UI-тестов.

Реализует ровно тот контракт data-testid, который описан в README:
страницы /orders и /users, фильтры, таблица с data-render-id, пагинация,
backdoor-API подготовки данных (/api/test-data/orders) и импорт заказов
из .xlsx с отдачей файла ошибок (/api/orders/import).

Запуск: python3 demo/server.py [порт]   (по умолчанию 8080)
Зависимостей нет — только стандартная библиотека Python 3.9+.
"""
import io
import json
import random
import re
import sys
import threading
import uuid
import zipfile
from xml.etree import ElementTree
from xml.sax.saxutils import escape
from datetime import date, timedelta
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs

LOCK = threading.RLock()
ORDERS = []
USERS = []

STATUSES = ["NEW", "PAID", "SHIPPED", "CANCELLED"]
ROLES = ["ADMIN", "MANAGER", "VIEWER"]


def seed_data():
    random.seed(20261113)
    today = date.today()
    for i in range(1, 13):
        ORDERS.append({
            "number": "ORD-BASE-%03d" % i,
            "customer": "BASELINE-%s" % random.choice(["ACME", "GLOBEX", "UMBRELLA"]),
            "status": STATUSES[i % len(STATUSES)],
            "total": round(100 + i * 137.5, 2),
            "createdAt": (today - timedelta(days=i * 3)).isoformat(),
        })
    for i in range(1, 15):
        USERS.append({
            "email": "user%02d@example.com" % i,
            "fullName": "Пользователь %02d" % i,
            "role": ROLES[i % len(ROLES)],
            "active": i % 4 != 0,
            "lastLogin": (today - timedelta(days=i)).isoformat(),
        })


def order_view(o):
    return {
        "number": o["number"],
        "customer": o["customer"],
        "status": o["status"].lower(),
        "total": o["total"],
        "createdAt": o["createdAt"],
    }


def user_view(u):
    return {
        "email": u["email"],
        "fullName": u["fullName"],
        "role": u["role"].lower(),
        "active": u["active"],
        "lastLogin": u["lastLogin"],
    }


def param(q, name, default=""):
    return q.get(name, [default])[0]


def paginate(rows, q):
    size = int(param(q, "size", "25") or 25)
    page = int(param(q, "page", "1") or 1)
    total = len(rows)
    start = (page - 1) * size
    return {"rows": rows[start:start + size], "total": total}


def sort_rows(rows, q, keys):
    column = param(q, "sort")
    if not column or column not in keys:
        return rows
    field = keys[column]
    return sorted(rows, key=lambda r: r[field], reverse=param(q, "dir") == "desc")


def query_orders(q):
    with LOCK:
        rows = [order_view(o) for o in ORDERS]
    customer = param(q, "customer").strip().lower()
    if customer:
        rows = [r for r in rows if customer in r["customer"].lower()]
    statuses = [s for s in param(q, "status").split(",") if s]
    if statuses:
        rows = [r for r in rows if r["status"] in statuses]
    date_from = param(q, "createdFrom")
    if date_from:
        rows = [r for r in rows if r["createdAt"] >= date_from]
    date_to = param(q, "createdTo")
    if date_to:
        rows = [r for r in rows if r["createdAt"] <= date_to]
    rows = sort_rows(rows, q, {
        "order-number": "number", "customer": "customer", "status": "status",
        "total": "total", "created-at": "createdAt",
    })
    return paginate(rows, q)


def query_users(q):
    with LOCK:
        rows = [user_view(u) for u in USERS]
    email = param(q, "email").strip().lower()
    if email:
        rows = [r for r in rows if email in r["email"].lower()]
    roles = [r for r in param(q, "role").split(",") if r]
    if roles:
        rows = [r for r in rows if r["role"] in roles]
    if param(q, "onlyActive") == "true":
        rows = [r for r in rows if r["active"]]
    rows = sort_rows(rows, q, {
        "email": "email", "full-name": "fullName", "role": "role",
        "active": "active", "last-login": "lastLogin",
    })
    return paginate(rows, q)


# ---------------------------------------------------------------- импорт xlsx
# Минимальная работа с .xlsx без сторонних библиотек: xlsx — это zip с XML внутри.

IMPORT_HEADERS = ["Номер", "Клиент", "Статус", "Сумма", "Дата создания"]
ERROR_HEADER = "Ошибка"
STATUS_BY_LABEL = {"Новый": "NEW", "Оплачен": "PAID", "Отгружен": "SHIPPED", "Отменён": "CANCELLED"}
ERROR_REPORTS = {}
NS = {"m": "http://schemas.openxmlformats.org/spreadsheetml/2006/main"}


def column_index(ref):
    letters = re.match(r"[A-Z]+", ref).group(0)
    index = 0
    for ch in letters:
        index = index * 26 + (ord(ch) - 64)
    return index - 1


def read_xlsx(data):
    """Первый лист -> список строк (каждая — список текстовых/числовых значений)."""
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        shared = []
        if "xl/sharedStrings.xml" in z.namelist():
            for si in ElementTree.fromstring(z.read("xl/sharedStrings.xml")).findall("m:si", NS):
                shared.append("".join(t.text or "" for t in si.iter("{%s}t" % NS["m"])))
        sheet = ElementTree.fromstring(z.read("xl/worksheets/sheet1.xml"))
    rows = []
    for row in sheet.find("m:sheetData", NS).findall("m:row", NS):
        values = {}
        for c in row.findall("m:c", NS):
            kind = c.get("t")
            v = c.find("m:v", NS)
            if kind == "s":
                value = shared[int(v.text)]
            elif kind == "inlineStr":
                value = "".join(t.text or "" for t in c.iter("{%s}t" % NS["m"]))
            elif v is None:
                value = ""
            elif kind in ("str", "b"):
                value = v.text
            else:
                value = float(v.text)
            values[column_index(c.get("r"))] = value
        width = max(values) + 1 if values else 0
        rows.append([values.get(i, "") for i in range(width)])
    return rows


def write_xlsx(rows):
    """Список строк -> байты .xlsx (все ячейки — inline-строки)."""
    def cell(ref, value):
        return '<c r="%s" t="inlineStr"><is><t>%s</t></is></c>' % (ref, escape(str(value)))

    def ref(r, c):
        return chr(65 + c) + str(r + 1)

    sheet_rows = "".join(
        '<row r="%d">%s</row>' % (r + 1, "".join(cell(ref(r, c), v) for c, v in enumerate(row)))
        for r, row in enumerate(rows))
    files = {
        "[Content_Types].xml":
            '<?xml version="1.0" encoding="UTF-8"?>'
            '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
            '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
            '<Default Extension="xml" ContentType="application/xml"/>'
            '<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>'
            '<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>'
            '</Types>',
        "_rels/.rels":
            '<?xml version="1.0" encoding="UTF-8"?>'
            '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
            '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>'
            '</Relationships>',
        "xl/workbook.xml":
            '<?xml version="1.0" encoding="UTF-8"?>'
            '<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" '
            'xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">'
            '<sheets><sheet name="Ошибки" sheetId="1" r:id="rId1"/></sheets></workbook>',
        "xl/_rels/workbook.xml.rels":
            '<?xml version="1.0" encoding="UTF-8"?>'
            '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
            '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>'
            '</Relationships>',
        "xl/worksheets/sheet1.xml":
            '<?xml version="1.0" encoding="UTF-8"?>'
            '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">'
            '<sheetData>%s</sheetData></worksheet>' % sheet_rows,
    }
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as z:
        for name, content in files.items():
            z.writestr(name, content.encode("utf-8"))
    return buf.getvalue()


def excel_date(value):
    """Дата приходит числом (серийный номер Excel) — так её пишет POI при формате ячейки «дата»."""
    if isinstance(value, float):
        return (date(1899, 12, 30) + timedelta(days=int(value))).isoformat()
    match = re.fullmatch(r"(\d{2})\.(\d{2})\.(\d{4})", str(value).strip())
    if match:
        return "%s-%s-%s" % (match.group(3), match.group(2), match.group(1))
    raise ValueError("неверная дата «%s», ожидается дд.мм.гггг" % value)


def text_value(value):
    if isinstance(value, float) and value.is_integer():
        return str(int(value))
    return str(value).strip()


def import_orders(data):
    try:
        rows = read_xlsx(data)
    except Exception:
        return {"status": "error", "message": "Файл не является корректным .xlsx"}
    if not rows:
        return {"status": "error", "message": "Файл пустой"}
    headers = [text_value(h) for h in rows[0]]
    missing = [h for h in IMPORT_HEADERS if h not in headers]
    if missing:
        return {"status": "error", "message": "Нет обязательных колонок: " + ", ".join(missing)}
    idx = {h: headers.index(h) for h in IMPORT_HEADERS}

    orders, failed = [], []
    for row in rows[1:]:
        row = row + [""] * (len(headers) - len(row))
        if all(text_value(v) == "" for v in row):
            continue
        get = lambda h: row[idx[h]]
        errors = []
        number, customer = text_value(get("Номер")), text_value(get("Клиент"))
        if not number:
            errors.append("не заполнен номер")
        if not customer:
            errors.append("не заполнен клиент")
        status = STATUS_BY_LABEL.get(text_value(get("Статус")))
        if status is None:
            errors.append("неизвестный статус «%s»" % text_value(get("Статус")))
        total = get("Сумма")
        if not isinstance(total, float):
            try:
                total = float(text_value(total).replace(",", "."))
            except ValueError:
                errors.append("сумма «%s» не является числом" % text_value(total))
                total = None
        if total is not None and total <= 0:
            errors.append("сумма должна быть больше нуля")
        try:
            created = excel_date(get("Дата создания"))
        except ValueError as e:
            errors.append(str(e))
            created = None
        if errors:
            shown = [text_value(v) for v in row[:len(headers)]]
            if created:
                shown[idx["Дата создания"]] = "%s.%s.%s" % tuple(reversed(created.split("-")))
            failed.append(shown + ["; ".join(errors)])
        else:
            orders.append({"number": number, "customer": customer, "status": status,
                           "total": round(total, 2), "createdAt": created})

    if failed:
        report_id = uuid.uuid4().hex[:12]
        with LOCK:
            ERROR_REPORTS[report_id] = write_xlsx([headers + [ERROR_HEADER]] + failed)
        return {"status": "error",
                "message": "Строк с ошибками: %d. Файл не загружен." % len(failed),
                "reportUrl": "/api/orders/import/errors/%s.xlsx" % report_id}
    with LOCK:
        ORDERS.extend(orders)
    return {"status": "success", "message": "Загружено заказов: %d" % len(orders)}


PAGE_HTML = r"""<!DOCTYPE html>
<html lang="ru">
<head>
<meta charset="utf-8">
<title>Реестры — демо-стенд</title>
<style>
  body { font-family: system-ui, sans-serif; margin: 24px; color: #1a1a1a; }
  nav a { margin-right: 16px; }
  .filter-bar { display: flex; gap: 16px; align-items: flex-start; flex-wrap: wrap;
                padding: 12px; border: 1px solid #ddd; border-radius: 8px; }
  .filter { position: relative; display: flex; flex-direction: column; gap: 4px; }
  .filter .label { font-size: 12px; color: #666; }
  .options { position: absolute; top: 100%; left: 0; z-index: 10; background: #fff;
             border: 1px solid #bbb; border-radius: 6px; padding: 4px; display: flex; flex-direction: column; }
  .chip { background: #eef; border-radius: 10px; padding: 1px 8px; margin-right: 4px; font-size: 12px; }
  table { border-collapse: collapse; width: 100%; margin-top: 16px; }
  th, td { border-bottom: 1px solid #eee; padding: 6px 10px; text-align: left; font-size: 14px; }
  th button { background: none; border: none; cursor: pointer; font-weight: 600; padding: 0; }
  .loader { padding: 12px; color: #888; }
  .empty { padding: 24px; color: #888; }
  .pagination { display: flex; gap: 12px; align-items: center; margin-top: 16px; flex-wrap: wrap; }
  .pagination button[aria-current="page"] { font-weight: 700; text-decoration: underline; }
  .import { margin: 12px 0; padding: 12px; border: 1px dashed #bbb; border-radius: 8px; }
  .import [data-status="error"] { color: #b00020; }
  .import [data-status="success"] { color: #1b7f3b; }
</style>
</head>
<body>
<nav><a href="/orders">Orders</a><a href="/users">Users</a></nav>
<h1 id="title"></h1>
<div data-testid="page-__PAGE__">
  <div data-testid="__PAGE__-import" class="import" style="display:none">
    <strong>Импорт из .xlsx</strong>
    <input type="file" accept=".xlsx" data-testid="upload-input">
    <button type="button" data-testid="upload-submit">Загрузить</button>
    <div data-testid="upload-result" data-status="idle" style="display:none">
      <span data-testid="upload-message"></span>
      <a data-testid="upload-error-report" style="display:none">Скачать файл с ошибками</a>
    </div>
  </div>
  <div data-testid="filter-bar" class="filter-bar"></div>
  <div data-testid="__PAGE__-table" data-render-id="0">
    <div data-testid="table-loader" class="loader" style="display:none">Загрузка…</div>
    <table><thead><tr id="head-row"></tr></thead><tbody id="body"></tbody></table>
    <div data-testid="table-empty" class="empty" style="display:none">Нет данных по заданным условиям</div>
  </div>
  <div data-testid="pagination" class="pagination">
    <span data-testid="page-summary"></span>
    <button type="button" data-testid="page-prev">&larr;</button>
    <span id="page-numbers"></span>
    <button type="button" data-testid="page-next">&rarr;</button>
    <select data-testid="page-size">
      <option value="10">10</option>
      <option value="25" selected>25</option>
      <option value="50">50</option>
      <option value="100">100</option>
    </select>
  </div>
</div>
<script>
const PAGE = "__PAGE__";
const money = v => v.toLocaleString('ru-RU', {minimumFractionDigits: 2, maximumFractionDigits: 2}) + ' \u20BD';
const dmy = iso => { const p = iso.split('-'); return p[2] + '.' + p[1] + '.' + p[0]; };
const iso = dmyText => { const p = dmyText.trim().split('.'); return p.length === 3 ? p[2] + '-' + p[1] + '-' + p[0] : ''; };
const ORDER_STATUS = {new: 'Новый', paid: 'Оплачен', shipped: 'Отгружен', cancelled: 'Отменён'};
const USER_ROLE = {admin: 'Администратор', manager: 'Менеджер', viewer: 'Наблюдатель'};

const CFG = {
  orders: {
    title: 'Заказы', api: '/api/orders',
    filters: [
      {key: 'customer', param: 'customer', type: 'text', label: 'Клиент'},
      {key: 'status', param: 'status', type: 'select', label: 'Статус',
       options: Object.keys(ORDER_STATUS).map(id => [id, ORDER_STATUS[id]])},
      {key: 'created-at', param: 'created', type: 'daterange', label: 'Создан'}
    ],
    columns: [
      {id: 'order-number', title: 'Номер', text: r => r.number},
      {id: 'customer', title: 'Клиент', text: r => r.customer},
      {id: 'status', title: 'Статус', text: r => ORDER_STATUS[r.status], value: r => r.status},
      {id: 'total', title: 'Сумма', text: r => money(r.total)},
      {id: 'created-at', title: 'Создан', text: r => dmy(r.createdAt)}
    ],
    rowId: r => r.number
  },
  users: {
    title: 'Пользователи', api: '/api/users',
    filters: [
      {key: 'email', param: 'email', type: 'text', label: 'E-mail'},
      {key: 'role', param: 'role', type: 'select', label: 'Роль',
       options: Object.keys(USER_ROLE).map(id => [id, USER_ROLE[id]])},
      {key: 'only-active', param: 'onlyActive', type: 'toggle', label: 'Только активные'}
    ],
    columns: [
      {id: 'email', title: 'E-mail', text: r => r.email},
      {id: 'full-name', title: 'ФИО', text: r => r.fullName},
      {id: 'role', title: 'Роль', text: r => USER_ROLE[r.role], value: r => r.role},
      {id: 'active', title: 'Активен', text: r => r.active ? 'Да' : 'Нет', value: r => String(r.active)},
      {id: 'last-login', title: 'Последний вход', text: r => dmy(r.lastLogin)}
    ],
    rowId: r => r.email
  }
};

const cfg = CFG[PAGE];
const state = {page: 1, size: 25, sort: '', dir: '', renderId: 0, total: 0};
const tableRoot = document.querySelector('[data-testid="' + PAGE + '-table"]');

function el(html) {
  const t = document.createElement('template');
  t.innerHTML = html.trim();
  return t.content.firstElementChild;
}
function box(key) { return document.querySelector('[data-testid="filter-' + key + '"]'); }

function buildFilters() {
  const bar = document.querySelector('[data-testid="filter-bar"]');
  cfg.filters.forEach(f => {
    const wrap = el('<div class="filter" data-testid="filter-' + f.key + '"></div>');
    wrap.appendChild(el('<span class="label">' + f.label + '</span>'));
    if (f.type === 'text') {
      wrap.appendChild(el('<input type="text" data-testid="filter-value">'));
    } else if (f.type === 'toggle') {
      wrap.appendChild(el('<input type="checkbox" data-testid="filter-value">'));
    } else if (f.type === 'daterange') {
      wrap.appendChild(el('<input type="text" placeholder="дд.мм.гггг" data-testid="filter-date-from">'));
      wrap.appendChild(el('<input type="text" placeholder="дд.мм.гггг" data-testid="filter-date-to">'));
    } else if (f.type === 'select') {
      const toggle = el('<button type="button" data-testid="filter-toggle">выбрать…</button>');
      const chips = el('<span class="chips"></span>');
      const clear = el('<button type="button" data-testid="filter-clear" style="display:none">× сбросить</button>');
      const opts = el('<div class="options" data-testid="filter-options" style="display:none"></div>');
      f.options.forEach(pair => {
        const opt = el('<button type="button" data-testid="option-' + pair[0] + '">' + pair[1] + '</button>');
        opt.addEventListener('click', () => toggleOption(wrap, pair[0], pair[1]));
        opts.appendChild(opt);
      });
      toggle.addEventListener('click', () => {
        opts.style.display = opts.style.display === 'none' ? 'flex' : 'none';
      });
      clear.addEventListener('click', () => clearChips(wrap));
      wrap.appendChild(toggle);
      wrap.appendChild(chips);
      wrap.appendChild(clear);
      wrap.appendChild(opts);
    }
    bar.appendChild(wrap);
  });
  const apply = el('<button type="button" data-testid="filters-apply">Применить</button>');
  const reset = el('<button type="button" data-testid="filters-reset">Сбросить</button>');
  apply.addEventListener('click', () => { state.page = 1; load(); });
  reset.addEventListener('click', () => { resetFilters(); state.page = 1; load(); });
  bar.appendChild(apply);
  bar.appendChild(reset);
}

function toggleOption(wrap, id, label) {
  const chips = wrap.querySelector('.chips');
  const existing = chips.querySelector('[data-option="' + id + '"]');
  if (existing) {
    existing.remove();
  } else {
    chips.appendChild(el('<span class="chip" data-testid="selected-option" data-option="' + id + '">' + label + '</span>'));
  }
  syncClear(wrap);
}
function clearChips(wrap) {
  wrap.querySelector('.chips').innerHTML = '';
  syncClear(wrap);
}
function syncClear(wrap) {
  const has = wrap.querySelectorAll('[data-testid="selected-option"]').length > 0;
  wrap.querySelector('[data-testid="filter-clear"]').style.display = has ? 'inline-block' : 'none';
}

function resetFilters() {
  cfg.filters.forEach(f => {
    const wrap = box(f.key);
    if (f.type === 'text') { wrap.querySelector('[data-testid="filter-value"]').value = ''; }
    if (f.type === 'toggle') { wrap.querySelector('[data-testid="filter-value"]').checked = false; }
    if (f.type === 'daterange') {
      wrap.querySelector('[data-testid="filter-date-from"]').value = '';
      wrap.querySelector('[data-testid="filter-date-to"]').value = '';
    }
    if (f.type === 'select') { clearChips(wrap); }
  });
}

function query() {
  const p = new URLSearchParams();
  cfg.filters.forEach(f => {
    const wrap = box(f.key);
    if (f.type === 'text') {
      const v = wrap.querySelector('[data-testid="filter-value"]').value.trim();
      if (v) { p.set(f.param, v); }
    } else if (f.type === 'toggle') {
      if (wrap.querySelector('[data-testid="filter-value"]').checked) { p.set(f.param, 'true'); }
    } else if (f.type === 'daterange') {
      const from = iso(wrap.querySelector('[data-testid="filter-date-from"]').value);
      const to = iso(wrap.querySelector('[data-testid="filter-date-to"]').value);
      if (from) { p.set(f.param + 'From', from); }
      if (to) { p.set(f.param + 'To', to); }
    } else if (f.type === 'select') {
      const ids = Array.prototype.map.call(
        wrap.querySelectorAll('[data-testid="selected-option"]'), c => c.getAttribute('data-option'));
      if (ids.length) { p.set(f.param, ids.join(',')); }
    }
  });
  p.set('page', String(state.page));
  p.set('size', String(state.size));
  if (state.sort) { p.set('sort', state.sort); p.set('dir', state.dir); }
  return p;
}

function ariaOf(columnId) {
  if (state.sort !== columnId) { return 'none'; }
  return state.dir === 'asc' ? 'ascending' : 'descending';
}

function renderHead() {
  const head = document.getElementById('head-row');
  head.innerHTML = '';
  cfg.columns.forEach(c => {
    const th = el('<th></th>');
    const btn = el('<button type="button" data-testid="sort-' + c.id + '" aria-sort="' + ariaOf(c.id) + '">' + c.title + '</button>');
    btn.addEventListener('click', () => {
      if (state.sort !== c.id) { state.sort = c.id; state.dir = 'asc'; }
      else if (state.dir === 'asc') { state.dir = 'desc'; }
      else { state.sort = ''; state.dir = ''; }
      load();
    });
    th.appendChild(btn);
    head.appendChild(th);
  });
}

function renderRows(rows) {
  const body = document.getElementById('body');
  body.innerHTML = '';
  rows.forEach(r => {
    const tr = el('<tr data-testid="table-row" data-row-id="' + cfg.rowId(r) + '"></tr>');
    cfg.columns.forEach(c => {
      const value = c.value ? ' data-value="' + c.value(r) + '"' : '';
      tr.appendChild(el('<td data-testid="cell-' + c.id + '"' + value + '>' + c.text(r) + '</td>'));
    });
    body.appendChild(tr);
  });
  document.querySelector('[data-testid="table-empty"]').style.display = rows.length ? 'none' : 'block';
}

function renderPagination(total) {
  const pages = Math.max(1, Math.ceil(total / state.size));
  if (state.page > pages) { state.page = pages; }
  const from = total === 0 ? 0 : (state.page - 1) * state.size + 1;
  const to = total === 0 ? 0 : Math.min(state.page * state.size, total);
  document.querySelector('[data-testid="page-summary"]').textContent = from + '\u2013' + to + ' из ' + total;
  const numbers = document.getElementById('page-numbers');
  numbers.innerHTML = '';
  if (total > 0) {
    for (let i = 1; i <= pages; i++) {
      const btn = el('<button type="button" data-testid="page-number" data-page="' + i + '">' + i + '</button>');
      if (i === state.page) { btn.setAttribute('aria-current', 'page'); }
      btn.addEventListener('click', () => { state.page = i; load(); });
      numbers.appendChild(btn);
    }
  }
  document.querySelector('[data-testid="page-prev"]').disabled = state.page <= 1 || total === 0;
  document.querySelector('[data-testid="page-next"]').disabled = state.page >= pages || total === 0;
}

function load() {
  const loader = tableRoot.querySelector('[data-testid="table-loader"]');
  loader.style.display = 'block';
  fetch(cfg.api + '?' + query().toString())
    .then(r => r.json())
    .then(data => {
      // Искусственная задержка: эмулируем асинхронную перерисовку реального приложения
      setTimeout(() => {
        state.total = data.total;
        renderHead();
        renderRows(data.rows);
        renderPagination(data.total);
        loader.style.display = 'none';
        state.renderId += 1;
        tableRoot.setAttribute('data-render-id', String(state.renderId));
      }, 180);
    });
}

document.getElementById('title').textContent = cfg.title;
document.querySelector('[data-testid="page-size"]').addEventListener('change', e => {
  state.size = parseInt(e.target.value, 10);
  state.page = 1;
  load();
});
document.querySelector('[data-testid="page-prev"]').addEventListener('click', () => { state.page -= 1; load(); });
document.querySelector('[data-testid="page-next"]').addEventListener('click', () => { state.page += 1; load(); });
function setupImport() {
  if (PAGE !== 'orders') { return; }
  const box = document.querySelector('[data-testid="orders-import"]');
  box.style.display = 'block';
  const input = box.querySelector('[data-testid="upload-input"]');
  const result = box.querySelector('[data-testid="upload-result"]');
  const message = box.querySelector('[data-testid="upload-message"]');
  const report = box.querySelector('[data-testid="upload-error-report"]');
  box.querySelector('[data-testid="upload-submit"]').addEventListener('click', () => {
    // Контракт: по нажатию статус сразу pending — тест ждёт смены на success|error
    result.setAttribute('data-status', 'pending');
    result.style.display = 'block';
    message.textContent = 'Загрузка…';
    report.style.display = 'none';
    report.removeAttribute('href');
    if (!input.files.length) {
      result.setAttribute('data-status', 'error');
      message.textContent = 'Файл не выбран';
      return;
    }
    fetch('/api/orders/import', {method: 'POST', body: input.files[0]})
      .then(r => r.json())
      .then(data => setTimeout(() => {
        message.textContent = data.message;
        if (data.reportUrl) {
          report.setAttribute('href', data.reportUrl);
          report.style.display = 'inline';
        }
        result.setAttribute('data-status', data.status);
      }, 300));
  });
}

buildFilters();
setupImport();
renderHead();
load();
</script>
</body>
</html>
"""


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        pass

    def _send(self, code, body, content_type):
        payload = body.encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)

    def _json(self, code, data):
        self._send(code, json.dumps(data, ensure_ascii=False), "application/json; charset=utf-8")

    def do_GET(self):
        url = urlparse(self.path)
        q = parse_qs(url.query)
        if url.path == "/":
            self.send_response(302)
            self.send_header("Location", "/orders")
            self.send_header("Content-Length", "0")
            self.end_headers()
        elif url.path in ("/orders", "/users"):
            page = url.path.strip("/")
            self._send(200, PAGE_HTML.replace("__PAGE__", page), "text/html; charset=utf-8")
        elif url.path == "/api/orders":
            self._json(200, query_orders(q))
        elif url.path == "/api/users":
            self._json(200, query_users(q))
        elif url.path.startswith("/api/orders/import/errors/"):
            report_id = url.path.rsplit("/", 1)[1].replace(".xlsx", "")
            with LOCK:
                content = ERROR_REPORTS.get(report_id)
            if content is None:
                self._json(404, {"error": "report not found"})
                return
            self.send_response(200)
            self.send_header("Content-Type",
                             "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
            self.send_header("Content-Disposition", 'attachment; filename="orders-import-errors.xlsx"')
            self.send_header("Content-Length", str(len(content)))
            self.end_headers()
            self.wfile.write(content)
        else:
            self._json(404, {"error": "not found: " + url.path})

    def do_POST(self):
        url = urlparse(self.path)
        if url.path == "/api/orders/import":
            length = int(self.headers.get("Content-Length", "0"))
            self._json(200, import_orders(self.rfile.read(length)))
            return
        if url.path != "/api/test-data/orders":
            self._json(404, {"error": "not found: " + url.path})
            return
        length = int(self.headers.get("Content-Length", "0"))
        seed = json.loads(self.rfile.read(length).decode("utf-8"))
        order = {
            "number": seed["number"],
            "customer": seed["customer"],
            "status": str(seed["status"]).upper(),
            "total": float(seed["total"]),
            "createdAt": seed["createdAt"],
        }
        with LOCK:
            ORDERS.append(order)
        self._json(201, {
            "number": order["number"],
            "customer": order["customer"],
            "status": order["status"],
            "total": order["total"],
            "createdAt": order["createdAt"],
        })

    def do_DELETE(self):
        url = urlparse(self.path)
        if url.path != "/api/test-data/orders":
            self._json(404, {"error": "not found: " + url.path})
            return
        prefix = param(parse_qs(url.query), "customerPrefix")
        with LOCK:
            before = len(ORDERS)
            kept = [o for o in ORDERS if not (prefix and o["customer"].startswith(prefix))]
            ORDERS[:] = kept
        self._json(200, {"deleted": before - len(kept)})


def main():
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8080
    seed_data()
    server = ThreadingHTTPServer(("0.0.0.0", port), Handler)
    print("Демо-стенд: http://localhost:%d/orders" % port)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        server.shutdown()


if __name__ == "__main__":
    main()
