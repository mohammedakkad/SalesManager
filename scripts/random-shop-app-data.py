#!/usr/bin/env python3
"""The data of an application that is signed in to the random shop (docs/kmp/random-shop.md), and the check of it afterwards.

make DIRECTORY    writes shop.db and settings.preferences_pb there; the account counts as confirmed by the server an hour ago
check DATABASE    fails unless the money, the stock and the statuses in the file add up
"""
import gzip
import shutil
import sqlite3
import sys
import time
from pathlib import Path

SHOP = 'QASHOP01'  # also in RandomShopTest


def varint(value):
    out = b''
    while value > 127:
        out += bytes([value & 127 | 128])
        value >>= 7
    return out + bytes([value])


def field(number, data):
    return varint(number << 3 | 2) + varint(len(data)) + data


def settings(values):
    """The file of Android's Preferences DataStore: a map of names to typed values."""
    out = b''
    for name, value in values.items():
        if isinstance(value, bool):
            data = varint(1 << 3) + varint(int(value))
        elif isinstance(value, int):
            data = varint(4 << 3) + varint(value)
        else:
            data = field(5, value.encode())
        out += field(1, field(1, name.encode()) + field(2, data))
    return out


def make(directory):
    directory.mkdir(parents=True, exist_ok=True)
    packed = Path(__file__).parent.parent / 'testing/random-shop/shop.db.gz'
    with gzip.open(packed) as source, open(directory / 'shop.db', 'wb') as target:
        shutil.copyfileobj(source, target)
    # Not just now: the clock of a device can be behind this one, and a confirmation from the future does not count.
    confirmed = int(time.time() - 3600) * 1000
    (directory / 'settings.preferences_pb').write_bytes(settings({
        'is_activated': True, 'merchant_code': SHOP, 'welcome_shown': True,
        'confirmed_merchant_code': SHOP, 'confirmed_merchant_at': confirmed,
    }))


def check(path):
    database = sqlite3.connect(path)
    database.row_factory = sqlite3.Row
    rows = lambda query: database.execute(query).fetchall()
    wrong = []
    expect = lambda right, what: right or wrong.append(what)

    expect(rows('PRAGMA integrity_check')[0][0] == 'ok', 'the file is damaged')
    refunds = {row[0]: row[1] for row in rows('SELECT originalTransactionId, SUM(totalRefund) FROM return_invoices GROUP BY 1')}
    people = {row[0] for row in rows('SELECT id FROM customers')}
    sales = rows('SELECT * FROM transactions')
    for sale in sales:
        whole = sale['amount'] if sale['originalAmount'] is None else sale['originalAmount']
        expect(abs(whole - refunds.get(sale['id'], 0) - sale['amount']) < 0.004 and sale['amount'] >= -0.004, f'sale {dict(sale)}, refunds {refunds.get(sale["id"])}')
        expect(sale['customerId'] in people, f'nobody has sale {sale["id"]}')
    units = rows('SELECT * FROM product_units')
    for unit in units:
        expect(unit['quantityInStock'] >= -1e-6 and unit['price'] >= 0, f'unit {dict(unit)}')
    movements = rows('SELECT * FROM stock_movements')
    for movement in movements:
        expect(abs(movement['quantityBefore'] + movement['quantity'] - movement['quantityAfter']) < 1e-6, f'movement {dict(movement)}')
    ends = {}
    for row in rows('SELECT cashBoxId, balanceAfter FROM cash_box_movements'):
        ends.setdefault(row[0], []).append(row[1])
    for box in rows('SELECT id, currentBalance FROM cash_boxes'):
        if box['id'] in ends:
            expect(any(abs(end - box['currentBalance']) < 0.004 for end in ends[box['id']]), f'no movement ends at the balance of box {dict(box)}')
    print(f'{len(sales)} sales, {len(refunds)} with returns, {len(units)} units, {len(movements)} stock movements, {len(people)} customers: '
          + (f'{len(wrong)} WRONG' if wrong else 'everything adds up'))
    for what in wrong[:20]:
        print('  ' + what)
    return not wrong


if __name__ == '__main__':
    command, target = sys.argv[1], Path(sys.argv[2])
    if command == 'make':
        make(target)
    elif not check(target):
        sys.exit(1)
