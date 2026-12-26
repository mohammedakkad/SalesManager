#!/usr/bin/env python3
"""A user of the finished application prints a sale and saves it as a file. Used by device-random-taps.sh.

device-print-and-save.py PACKAGE DATABASE REPORTS    the application shows the first page of the shop in DATABASE

The tests of the pages answer in the place of Android. Here Android itself opens its print page, asks for the storage
(before Android 10) and takes the file.
"""
import re
import sqlite3
import subprocess
import sys
import time
import xml.etree.ElementTree as ElementTree
from pathlib import Path

package, database, reports = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PERMISSION = 'android.permission.WRITE_EXTERNAL_STORAGE'
nodes = []


def adb(*command):
    return subprocess.run(['adb', *command], capture_output=True, timeout=60).stdout.decode(errors='replace')


def look():
    """What is on the screen now."""
    global nodes
    adb('shell', 'rm -f /sdcard/window.xml; uiautomator dump /sdcard/window.xml')
    try:
        nodes = [node.attrib for node in ElementTree.fromstring(adb('exec-out', 'cat', '/sdcard/window.xml')).iter('node')]
    except ElementTree.ParseError:
        nodes = []  # nothing was still enough to be read
    return nodes


def words():
    return ' | '.join(sorted({node[name] for node in nodes for name in ('text', 'content-desc') if node.get(name)}))


def fail(what):
    (reports / 'print-and-save.png').write_bytes(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout)
    print(f'On the screen of {sorted({node.get("package") for node in nodes})}: {words()}')
    print(adb('logcat', '-b', 'crash', '-d')[-3000:])
    print(f'::error title=Print and save::{what}')
    sys.exit(1)


def wait(right, what, seconds=60):
    """The first node on the screen that is right."""
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        for node in look():
            if right(node):
                return node
        time.sleep(0.5)
    fail(f'{what} did not come')


def says(text):
    return lambda node: text in (node.get('text'), node.get('content-desc'))


def tap(node):
    left, top, right, bottom = map(int, re.findall(r'-?\d+', node['bounds']))
    adb('shell', 'input', 'tap', str((left + right) // 2), str((top + bottom) // 2))


def tap_until(text, right, what, tries=3):
    """Taps, and again when the first tap was lost."""
    for _ in range(tries):
        tap(wait(says(text), f'The button "{text}"'))
        end = time.monotonic() + 15
        while time.monotonic() < end:
            for node in look():
                if right(node):
                    return node
    fail(f'{what} did not come')


version = int(adb('shell', 'getprop', 'ro.build.version.sdk'))
newest = {row[0] for row in sqlite3.connect(database).execute(
    'SELECT c.name FROM transactions t JOIN customers c ON c.id = t.customerId ORDER BY t.date DESC LIMIT 3')}
customer = None

# The newest sales are at the end of the first page, which can be longer than the screen.
for _ in range(6):
    customer = next((node['text'] for node in look() if node.get('text') in newest), None)
    if customer:
        break
    size = [int(number) for number in re.findall(r'\d+', adb('shell', 'wm', 'size'))][-2:]
    adb('shell', 'input', 'swipe', *map(str, (size[0] // 2, size[1] * 6 // 10, size[0] // 2, size[1] * 3 // 10, 400)))
    time.sleep(1)
if not customer:
    fail(f'None of the newest sales {newest} is on the first page')
tap_until(customer, says('تفاصيل العملية'), 'The page of the sale')

tap_until('طباعة', lambda node: 'print' in node.get('package', ''), 'The print page of Android')
print(f'Android {version}: the print page is open')
adb('shell', 'input', 'keyevent', 'KEYCODE_BACK')

tap_until('مشاركة PDF', says('الملف جاهز'), 'The file')
before = set(adb('shell', 'ls', '/sdcard/Download').split('\n'))
if version < 29:
    question = tap_until('تنزيل', lambda node: node.get('resource-id', '').endswith('permission_allow_button'), 'The question for the storage')
    tap(question)
    wait(says('تم حفظ الملف في التنزيلات'), 'The message about the saved file')
else:
    tap_until('تنزيل', says('تم حفظ الملف في التنزيلات'), 'The message about the saved file')
new = {name for name in adb('shell', 'ls', '/sdcard/Download').split('\n') if name.strip().endswith('.pdf')} - before
if not new:
    fail('No new file in the downloads')
print(f'Android {version}: saved {new}')
