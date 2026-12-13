"""Exercise an installed 钱管家 APK on a test emulator, without writing ledger data."""
import re
import subprocess
import time
import xml.etree.ElementTree as ET


PACKAGE = "com.qmgrjx.ledger"


def adb(*args):
    return subprocess.check_output(["adb", *args], timeout=25).decode("utf-8")


def wait_for(label):
    deadline = time.monotonic() + 30
    while time.monotonic() < deadline:
        dump = adb("exec-out", "uiautomator", "dump", "/dev/tty")
        if "</hierarchy>" in dump:
            root = ET.fromstring(dump.split("</hierarchy>", 1)[0] + "</hierarchy>")
            for node in root.iter("node"):
                if node.get("package") == PACKAGE and node.get("text") == label:
                    return [int(x) for x in re.findall(r"\d+", node.get("bounds"))]
        time.sleep(0.5)
    raise AssertionError(f"Could not find {label!r} in {PACKAGE}")


def main():
    adb("shell", "am", "start", "-W", "-S", "-n", PACKAGE + "/.MainActivity")
    wait_for("本月支出")
    for tab, heading in [("资产", "个人总资产"), ("统计", "按日"), ("我的", "账本管理"), ("账单", "本月支出")]:
        x1, y1, x2, y2 = wait_for(tab)
        adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
        wait_for(heading)
        print(f"OK {tab} — {heading}")


if __name__ == "__main__":
    main()
