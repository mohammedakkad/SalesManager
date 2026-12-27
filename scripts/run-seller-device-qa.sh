#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
set -e
mkdir -p /tmp/seller-qa-pdf
qa_stage="initialization"
qa_api_suffix=""
qa_logcat_pid=""
stop_device_logcat() {
  if [[ -n "$qa_logcat_pid" ]]; then
    kill "$qa_logcat_pid" 2>/dev/null || true
    wait "$qa_logcat_pid" 2>/dev/null || true
    qa_logcat_pid=""
  fi
}
# The tests stand still: the last one that started, and what the application is doing. "adb" itself may be what hangs.
show_standstill() {
  echo "The device tests did not end in time."
  timeout 30s adb devices || true
  timeout 30s adb logcat -d -v time -s TestRunner:V | tail -n 30 || true
  timeout 30s adb root || true
  timeout 30s adb wait-for-device || true
  for pid in $(timeout 30s adb shell ps -A 2>/dev/null | tr -d '\r' | awk '/com\.trader\.salesmanager/ {print $2}') \
      $(timeout 30s adb shell ps 2>/dev/null | tr -d '\r' | awk '/com\.trader\.salesmanager/ {print $2}'); do
    timeout 30s adb shell kill -3 "$pid" || true
  done
  sleep 5
  timeout 30s adb shell 'cat $(ls -t /data/anr/* | head -n 1)' | grep -A 45 '^"main"\|^"Instr' | head -n 160 || true
  # Without any test in the log above, the device may never have finished installing the application.
  echo "What the device was installing:"
  timeout 30s adb shell ps 2>/dev/null | tr -d '\r' | grep -E 'dex2oat|installd|app_process|package' || true
  timeout 30s adb logcat -d -v time -s PackageManager:I PackageInstaller:I installd:V dex2oat:V art:E | tail -n 40 || true
  timeout 30s adb shell pm list packages 2>/dev/null | grep trader || true
}
finish_device_qa() {
  result=$?
  stop_device_logcat
  [[ "$result" -ne 124 ]] || show_standstill
  # Also retain the final buffer for diagnostics; continuous capture preserves
  # early invoice notices even when that buffer no longer contains them.
  adb logcat -d -s SellerQaPdf:I >> /tmp/seller-qa-pdf/device-paths.log || true
  if [[ "$result" -ne 0 ]]; then
    adb logcat -b crash -d > /tmp/seller-qa-pdf/device-crash.log || true
    adb logcat -d -s PackageManager:I PackageInstaller:I installd:V > /tmp/seller-qa-pdf/device-installer.log || true
    adb shell df -k /data /data/local/tmp > /tmp/seller-qa-pdf/device-storage.log || true
    if [[ "$qa_stage" == "Android instrumentation" && "${SELLER_QA_ANDROID_API_ACTUAL:-}" == "24" ]]; then
      seller_probe_apk="$(python3 - <<'PYAPK'
import json
from pathlib import Path
path=Path('salesmanager/build/outputs/apk/debug/output-metadata.json')
if path.exists():
    data=json.loads(path.read_text())
    rows=data.get('elements',[])
    if len(rows)==1:
        apk=(path.parent/rows[0]['outputFile']).resolve()
        if apk.is_file(): print(apk)
PYAPK
)"
      if [[ -n "$seller_probe_apk" ]]; then
        # Diagnostic only, after preserving the original failure. Installing an offline
        # QA APK is not a passing instrumentation result and never changes result/$?.
        timeout 45s adb install --no-streaming -r -t "$seller_probe_apk" > /tmp/seller-qa-pdf/install-probe.log 2>&1 || true
        echo "The same file installed by hand:"; tail -n 5 /tmp/seller-qa-pdf/install-probe.log || true
      fi
    fi
  fi
  adb pull /data/local/tmp/seller-qa-pdf/. /tmp/seller-qa-pdf-recovery || true
  SELLER_QA_EXIT_CODE="$result" python3 scripts/summarize-device-tests.py --annotation || true
  echo "::notice title=Seller device QA exit$qa_api_suffix::stage=$qa_stage exit=$result"
  return "$result"
}
trap finish_device_qa EXIT
qa_stage="device SDK identity"
seller_device_api="$(adb shell getprop ro.build.version.sdk | tr -d '\r\n')"
if ! [[ "$seller_device_api" =~ ^[0-9]+$ ]]; then
  echo "::error title=Seller device identity::Missing actual Android SDK identity"
  exit 1
fi
if [[ -n "${SELLER_QA_ANDROID_API:-}" && "$seller_device_api" != "$SELLER_QA_ANDROID_API" ]]; then
  echo "::error title=Seller device identity::Expected API $SELLER_QA_ANDROID_API but device reports $seller_device_api"
  exit 1
fi
export SELLER_QA_ANDROID_API_ACTUAL="$seller_device_api"
# The app forces Arabic + RTL itself (AppLocale); these lanes deliberately run on an English
# device so the UI/PDF checks prove device-language independence. Record and require it.
qa_stage="device language"
seller_device_locale="$(adb shell getprop persist.sys.locale | tr -d '\r\n')"
[[ -z "$seller_device_locale" ]] && seller_device_locale="$(adb shell getprop ro.product.locale | tr -d '\r\n')"
echo "::notice title=Seller device language [API $seller_device_api]::$seller_device_locale"
if [[ "$seller_device_locale" != en* ]]; then
  echo "::error title=Seller device language::Expected an English device language, got '$seller_device_locale'"
  exit 1
fi
qa_api_suffix=" [API $seller_device_api]"
adb shell rm -rf /data/local/tmp/seller-qa-pdf
qa_stage="JVM coverage"
gradle --configure-on-demand --no-configuration-cache --no-daemon --max-workers=2 :app:qaCoverage :salesmanager:qaCoverage :app:qaAllJvmCoverage :salesmanager:qaAllJvmCoverage 2>&1 | tee /tmp/seller-qa-device-jvm-coverage.log
python3 - <<'PYEC'
from pathlib import Path
for path in Path('salesmanager/build/outputs/code_coverage').rglob('*.ec'):
    path.unlink()
PYEC
qa_stage="Android instrumentation"
adb logcat -v threadtime -s SellerQaPdf:I > /tmp/seller-qa-pdf/device-paths.log &
qa_logcat_pid=$!
# Building takes about five minutes and the tests one or two.
timeout 15m gradle -PsellerQaDeviceCoverage=true --configure-on-demand --no-configuration-cache --no-daemon --max-workers=2 :salesmanager:connectedDebugAndroidTest --stacktrace 2>&1 | tee /tmp/seller-qa-instrumentation.log
stop_device_logcat
qa_stage="instrumentation XML validation"
python3 scripts/check-device-qa-results.py
qa_stage="PDF extraction"
adb pull /data/local/tmp/seller-qa-pdf/. /tmp/seller-qa-pdf
test -s /tmp/seller-qa-pdf/invoice-content.pdf
test -s /tmp/seller-qa-pdf/invoice-long.pdf
test -s /tmp/seller-qa-pdf/customer-statement.pdf
test -s /tmp/seller-qa-pdf/monthly-report.pdf
test -s /tmp/seller-qa-pdf/invoice-return-viewmodel.pdf
test -s /tmp/seller-qa-pdf/customer-statement-long.pdf
test -s /tmp/seller-qa-pdf/invoice-manual-bank.pdf
test -s /tmp/seller-qa-pdf/invoice-full-return.pdf
test -s /tmp/seller-qa-pdf/invoice-fractional-logo.pdf
test -s /tmp/seller-qa-pdf/monthly-report-empty.pdf
qa_stage="PDF path/hash provenance validation"
python3 scripts/check-device-pdf-provenance.py
qa_stage="PDFBox content verification"
gradle -p qa/pdf-verifier --no-daemon -PpdfFixtureDir=/tmp/seller-qa-pdf test
python3 scripts/summarize-device-tests.py --check

qa_stage="combined JaCoCo execution"
gradle --configure-on-demand --no-configuration-cache --no-daemon --max-workers=2 :app:qaCombinedCoverage :salesmanager:qaCombinedCoverage :app:qaAllCombinedCoverage :salesmanager:qaAllCombinedCoverage 2>&1 | tee /tmp/seller-qa-combined-coverage.log
qa_stage="combined coverage integrity validation"
python3 scripts/report-device-coverage.py
python3 scripts/report-suite-coverage.py --device --log /tmp/seller-qa-combined-coverage.log
qa_stage="complete"
