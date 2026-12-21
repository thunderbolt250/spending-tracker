"""
Spending Tracker PC - shows the phone's M-Money records, one account at a time, so names can be
copied into a Google Sheet. Talks to the phone app's "Share with PC" server on the local network.
"""
import ctypes
import ipaddress
import json
import os
import socket
import subprocess
import sys
import threading
import time
import tkinter as tk
import urllib.error
import urllib.parse
import urllib.request
from datetime import date, datetime, timedelta
from tkinter import messagebox, ttk

APP = "Spending Tracker PC"
HTTP_PORT = 8765
DISCOVERY_PORT = 8766
DISCOVER = b"SPENDTRACK_DISCOVER"
REFRESH_MS = 20_000
CONFIG_DIR = os.path.join(os.environ.get("APPDATA", os.path.expanduser("~")), "SpendingTrackerPC")
CONFIG_PATH = os.path.join(CONFIG_DIR, "config.json")

# Dark palette, same as the phone app
BG = "#0E1116"
SURFACE = "#1B2029"
SURFACE_HIGH = "#252C38"
BORDER = "#2E3644"
TEXT = "#E6E9EF"
MUTED = "#9AA3B2"
BLUE = "#0A6CFF"
BLUE_DARK = "#0046B8"
GREEN = "#22C55E"
RED = "#EF4444"
AMBER = "#F59E0B"


def set_icon(window):
    try:
        window.iconbitmap(resource("app.ico"))
    except tk.TclError:
        pass


def create_desktop_shortcut():
    """Put a "Spending Tracker PC" shortcut on the desktop pointing at this exe. Returns True on success."""
    if not getattr(sys, "frozen", False):
        return False
    script = (
        "$d = [Environment]::GetFolderPath('Desktop');"
        "$s = (New-Object -ComObject WScript.Shell).CreateShortcut((Join-Path $d 'Spending Tracker PC.lnk'));"
        "$s.TargetPath = $env:ST_EXE; $s.WorkingDirectory = Split-Path $env:ST_EXE;"
        "$s.IconLocation = $env:ST_EXE + ',0'; $s.Description = 'Spending Tracker PC'; $s.Save()"
    )
    try:
        result = subprocess.run(
            ["powershell", "-NoProfile", "-NonInteractive", "-Command", script],
            env={**os.environ, "ST_EXE": sys.executable}, capture_output=True, timeout=30,
            creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
        )
        return result.returncode == 0
    except (OSError, subprocess.SubprocessError):
        return False


def dark_title_bar(window):
    """Ask Windows 10/11 to draw this window's title bar dark."""
    try:
        window.update_idletasks()
        hwnd = ctypes.windll.user32.GetParent(window.winfo_id())
        value = ctypes.c_int(1)
        for attr in (20, 19):  # DWMWA_USE_IMMERSIVE_DARK_MODE (newer, then older builds)
            if ctypes.windll.dwmapi.DwmSetWindowAttribute(hwnd, attr, ctypes.byref(value), ctypes.sizeof(value)) == 0:
                break
    except Exception:
        pass


# Local addresses must never go through a system proxy
_opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def resource(name):
    """Path of a file bundled next to the script (or inside the PyInstaller exe)."""
    return os.path.join(getattr(sys, "_MEIPASS", os.path.dirname(os.path.abspath(__file__))), name)


# ---------------------------------------------------------------- config

class Config:
    def __init__(self):
        self.data = {}
        try:
            with open(CONFIG_PATH, encoding="utf-8") as f:
                self.data = json.load(f)
        except (OSError, ValueError):
            pass
        self.copied = set(self.data.get("copied", []))

    def get(self, key, default=None):
        return self.data.get(key, default)

    def set(self, **values):
        self.data.update(values)
        self.save()

    def save(self):
        self.data["copied"] = sorted(self.copied)
        os.makedirs(CONFIG_DIR, exist_ok=True)
        tmp = CONFIG_PATH + ".tmp"
        with open(tmp, "w", encoding="utf-8") as f:
            json.dump(self.data, f, indent=1)
        os.replace(tmp, CONFIG_PATH)

class PhoneError(Exception):
    pass


class AuthError(PhoneError):
    pass


class Phone:
    def __init__(self, host, port, pin):
        self.host, self.port, self.pin = host, int(port), pin

    def _request(self, method, path, params=None, body=None, timeout=10):
        url = f"http://{self.host}:{self.port}{path}"
        if params:
            url += "?" + urllib.parse.urlencode(params)
        data = json.dumps(body).encode("utf-8") if body is not None else None
        req = urllib.request.Request(url, data=data, method=method, headers={
            "Authorization": f"Bearer {self.pin}", "Content-Type": "application/json"})
        try:
            with _opener.open(req, timeout=timeout) as r:
                return json.loads(r.read().decode("utf-8"))
        except urllib.error.HTTPError as e:
            try:
                msg = json.loads(e.read().decode("utf-8")).get("error") or str(e)
            except Exception:
                msg = str(e)
            if e.code == 401:
                raise AuthError(msg)
            raise PhoneError(msg)
        except (urllib.error.URLError, OSError, ValueError):
            raise PhoneError(f"Can't reach the phone at {self.host}. Check that \"Share with PC\" is on "
                             f"and the phone is on the same Wi-Fi.")

    def info(self):
        return self._request("GET", "/api/info")

    def transactions(self, account_id):
        return self._request("GET", "/api/transactions", {"account": account_id, "type": "ALL"})["transactions"]

    def sheet_status(self):
        """The phone's own Google Sheet sending: {configured, accountId, pending, last}."""
        return self._request("GET", "/api/sheet")




def local_ipv4s():
    ips = set()
    try:
        for info in socket.getaddrinfo(socket.gethostname(), None, socket.AF_INET):
            ips.add(info[4][0])
    except OSError:
        pass
    try:  # the interface used for the default route
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("10.255.255.255", 1))
        ips.add(s.getsockname()[0])
        s.close()
    except OSError:
        pass
    return [ip for ip in ips if not ip.startswith(("127.", "169.254."))]


def discover(timeout=2.5):
    """Find phones with "Share with PC" on. Returns [(ip, port, device name)]."""
    found = {}
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    s.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
    s.settimeout(0.3)
    s.bind(("", 0))
    targets = {"255.255.255.255"}
    for ip in local_ipv4s():
        targets.add(str(ipaddress.ip_network(f"{ip}/24", strict=False).broadcast_address))
    end, next_send = time.time() + timeout, 0.0
    while time.time() < end:
        if time.time() >= next_send:
            for t in targets:
                try:
                    s.sendto(DISCOVER, (t, DISCOVERY_PORT))
                except OSError:
                    pass
            next_send = time.time() + 0.8
        try:
            data, addr = s.recvfrom(512)
        except (socket.timeout, OSError):
            continue
        parts = data.decode("utf-8", "replace").split(" ", 3)
        if len(parts) >= 3 and parts[0] == "SPENDTRACK":
            found[addr[0]] = (addr[0], int(parts[2]), parts[3] if len(parts) > 3 else addr[0])
    s.close()
    return list(found.values())


# ---------------------------------------------------------------- helpers

def balance_gaps(records):
    """
    key -> money that came in just before that record without an SMS of its own: its SMS balance is higher
    than the previous SMS balance plus its own change. Uses every SMS of the account, money in and out.
    """
    gaps, prev = {}, None
    for r in sorted((r for r in records if r.get("fromSms") and r.get("balanceAfter") is not None),
                    key=lambda r: (r["timestamp"], r["key"])):
        if prev is not None:
            change = r["amount"] if r["income"] else -(r["amount"] + r.get("fee", 0))
            gap = r["balanceAfter"] - (prev + change)
            if gap > 0:
                gaps[r["key"]] = gap
        prev = r["balanceAfter"]
    return gaps


def money(n):
    return f"{int(n):,}"


def parse_day(text):
    text = text.strip()
    for fmt in ("%Y-%m-%d", "%d/%m/%Y", "%d-%m-%Y", "%d %b %Y", "%d %B %Y"):
        try:
            return datetime.strptime(text, fmt).date()
        except ValueError:
            pass
    return None


def ms_to_dt(ms):
    return datetime.fromtimestamp(ms / 1000)


# ---------------------------------------------------------------- dialogs

class ConnectDialog(tk.Toplevel):
    """Find the phone on the network (or type its address) and enter the PIN."""

    def __init__(self, app, message=""):
        super().__init__(app.root)
        self.app = app
        self.title("Connect to your phone")
        set_icon(self)
        self.configure(bg=BG)
        dark_title_bar(self)
        self.transient(app.root)
        self.resizable(False, False)
        self.result = None
        pad = {"padx": 14, "pady": 4}

        ttk.Label(self, text="On your phone: Settings → Share with PC → turn on \"Share records with my PC\".\n"
                             "The PIN is shown there too.", justify="left").grid(row=0, column=0, columnspan=3, sticky="w", padx=14, pady=(14, 8))
        if message:
            ttk.Label(self, text=message, foreground=RED).grid(row=1, column=0, columnspan=3, sticky="w", **pad)

        ttk.Label(self, text="Phones found:").grid(row=2, column=0, sticky="nw", **pad)
        self.found = tk.Listbox(self, height=4, width=46, exportselection=False, bg=SURFACE, fg=TEXT,
                                selectbackground=BLUE, selectforeground="white", relief="flat",
                                highlightthickness=1, highlightbackground=BORDER, highlightcolor=BLUE)
        self.found.grid(row=2, column=1, sticky="we", **pad)
        self.found.bind("<<ListboxSelect>>", self._pick)
        self.search_btn = ttk.Button(self, text="Search again", command=self.search)
        self.search_btn.grid(row=2, column=2, sticky="n", **pad)

        ttk.Label(self, text="Phone address:").grid(row=3, column=0, sticky="w", **pad)
        self.host = tk.StringVar(value=app.config.get("host", ""))
        ttk.Entry(self, textvariable=self.host, width=30).grid(row=3, column=1, sticky="w", **pad)

        ttk.Label(self, text="PIN:").grid(row=4, column=0, sticky="w", **pad)
        self.pin = tk.StringVar(value=app.config.get("pin", ""))
        pin_entry = ttk.Entry(self, textvariable=self.pin, width=12, font=("Segoe UI", 12))
        pin_entry.grid(row=4, column=1, sticky="w", **pad)

        self.status = ttk.Label(self, text="")
        self.status.grid(row=5, column=0, columnspan=3, sticky="w", **pad)
        btns = ttk.Frame(self)
        btns.grid(row=6, column=0, columnspan=3, sticky="e", padx=14, pady=(4, 14))
        self.connect_btn = ttk.Button(btns, text="Connect", command=self.connect, style="Accent.TButton")
        self.connect_btn.pack(side="right")
        ttk.Button(btns, text="Cancel", command=self.destroy).pack(side="right", padx=8)
        self.bind("<Return>", lambda e: self.connect())
        self.bind("<Escape>", lambda e: self.destroy())
        self.phones = []
        pin_entry.focus_set()
        self.search()
        self.grab_set()

    def search(self):
        self.search_btn.state(["disabled"])
        self.status.config(text="Searching the network…", foreground="")
        self.app.run_bg(discover, self._found, lambda e: self._found([]))

    def _found(self, phones):
        if not self.winfo_exists():
            return
        self.search_btn.state(["!disabled"])
        self.phones = phones
        self.found.delete(0, "end")
        for ip, port, name in phones:
            self.found.insert("end", f"{name}  ({ip})")
        if phones:
            self.found.selection_set(0)
            self._pick()
            self.status.config(text=f"Found {len(phones)} phone(s).")
        else:
            self.status.config(text="No phone found automatically. Type the address shown on the phone, e.g. 192.168.1.20")

    def _pick(self, _=None):
        sel = self.found.curselection()
        if sel:
            self.host.set(self.phones[sel[0]][0])

    def connect(self):
        host = self.host.get().strip()
        if ":" in host:
            host, _, port = host.partition(":")
        else:
            port = HTTP_PORT
        pin = self.pin.get().strip()
        if not host or not pin:
            self.status.config(text="Enter the phone address and PIN.", foreground=RED)
            return
        phone = Phone(host, port, pin)
        self.connect_btn.state(["disabled"])
        self.status.config(text="Connecting…", foreground="")

        def ok(info):
            self.app.config.set(host=host, port=int(port), pin=pin)
            self.app.set_phone(phone, info)
            self.destroy()

        def fail(e):
            if self.winfo_exists():
                self.connect_btn.state(["!disabled"])
                self.status.config(text=str(e), foreground=RED)

        self.app.run_bg(phone.info, ok, fail)


class App:
    COLUMNS = [
        ("copied", "✓", 34, "center"),
        ("date", "Date", 140, "w"),
        ("name", "Name", 260, "w"),
        ("amount", "Amount", 100, "e"),
        ("balance", "Balance", 110, "e"),
        ("gap", "Missing SMS", 110, "e"),
        ("number", "Number", 120, "w"),
        ("message", "Sender message", 300, "w"),
        ("ftid", "FT Id", 120, "w"),
    ]
    DAY_FILTERS = ["Any time", "Today", "Yesterday", "This week", "This month", "Pick a day…"]

    def __init__(self, root):
        self.root = root
        self.config = Config()
        self.phone = None
        self.device = ""
        self.accounts = []
        self.records = []
        self.gaps = {}
        self.visible = []
        self.loading = False
        self.failures = 0

        root.title(APP)
        root.geometry(self.config.get("geometry", "1180x720"))
        root.minsize(900, 500)
        root.protocol("WM_DELETE_WINDOW", self.close)
        self._style()
        self._menu()
        self._toolbar()
        self._table()
        self._bottom()
        self._bind_keys()

        host, pin = self.config.get("host"), self.config.get("pin")
        if host and pin:
            self.phone = Phone(host, self.config.get("port", HTTP_PORT), pin)
            self.refresh()
        else:
            root.after(300, lambda: ConnectDialog(self))
        root.after(REFRESH_MS, self._auto_refresh)
        self._ensure_shortcut()

    # --- layout

    def _style(self):
        root = self.root
        style = ttk.Style(root)
        # "clam" is the built-in theme whose colours can all be changed
        style.theme_use("clam")
        scale = root.winfo_fpixels("1i") / 72
        root.configure(bg=BG)
        dark_title_bar(root)
        root.option_add("*Font", ("Segoe UI", 10))
        # Combobox drop-down lists and popup menus are plain Tk widgets
        root.option_add("*TCombobox*Listbox.background", SURFACE)
        root.option_add("*TCombobox*Listbox.foreground", TEXT)
        root.option_add("*TCombobox*Listbox.selectBackground", BLUE)
        root.option_add("*TCombobox*Listbox.selectForeground", "white")
        root.option_add("*Menu.background", SURFACE)
        root.option_add("*Menu.foreground", TEXT)
        root.option_add("*Menu.activeBackground", BLUE)
        root.option_add("*Menu.activeForeground", "white")
        root.option_add("*Menu.relief", "flat")

        style.configure(".", background=BG, foreground=TEXT, fieldbackground=SURFACE, bordercolor=BORDER,
                        lightcolor=BORDER, darkcolor=BORDER, troughcolor=BG, focuscolor=BLUE,
                        selectbackground=BLUE, selectforeground="white", insertcolor=TEXT, font=("Segoe UI", 10))
        style.configure("TLabel", background=BG, foreground=TEXT)
        style.configure("Big.TLabel", font=("Segoe UI", 11, "bold"))
        style.configure("TFrame", background=BG)
        style.configure("Bar.TFrame", background=SURFACE)

        style.configure("TButton", background=SURFACE_HIGH, foreground=TEXT, bordercolor=BORDER, padding=(12, 5))
        style.map("TButton", background=[("disabled", SURFACE), ("pressed", BLUE_DARK), ("active", "#323B4A")],
                  foreground=[("disabled", "#5D6676")], bordercolor=[("focus", BLUE)])
        style.configure("Accent.TButton", background=BLUE, foreground="white", bordercolor=BLUE)
        style.map("Accent.TButton", background=[("disabled", BLUE_DARK), ("pressed", BLUE_DARK), ("active", "#2B82FF")])

        # Menu bar buttons without the drop-down arrow
        style.layout("Bar.TMenubutton", [("Menubutton.border", {"sticky": "nswe", "children": [
            ("Menubutton.padding", {"sticky": "nswe", "children": [("Menubutton.label", {"sticky": "nswe"})]})]})])
        style.configure("Bar.TMenubutton", background=SURFACE, foreground=TEXT, padding=(12, 4), relief="flat", width=0)
        style.map("Bar.TMenubutton", background=[("active", SURFACE_HIGH), ("pressed", SURFACE_HIGH)])

        style.configure("TEntry", fieldbackground=SURFACE, foreground=TEXT, insertcolor=TEXT, padding=4)
        style.map("TEntry", bordercolor=[("focus", BLUE)], lightcolor=[("focus", BLUE)])
        style.configure("TCombobox", fieldbackground=SURFACE, background=SURFACE_HIGH, foreground=TEXT,
                        arrowcolor=TEXT, padding=4)
        style.map("TCombobox", fieldbackground=[("readonly", SURFACE)], foreground=[("readonly", TEXT)],
                  selectbackground=[("readonly", SURFACE)], selectforeground=[("readonly", TEXT)],
                  background=[("active", "#323B4A")], bordercolor=[("focus", BLUE)])

        for widget in ("TRadiobutton", "TCheckbutton"):
            style.configure(widget, background=BG, foreground=TEXT, indicatorbackground=SURFACE,
                            indicatorforeground="white", upperbordercolor=BORDER, lowerbordercolor=BORDER)
            style.map(widget, background=[("active", BG)], indicatorbackground=[("selected", BLUE), ("active", SURFACE_HIGH)])

        style.configure("Treeview", background=SURFACE, fieldbackground=SURFACE, foreground=TEXT,
                        bordercolor=BORDER, rowheight=int(22 * scale), font=("Segoe UI", 10))
        style.map("Treeview", background=[("selected", BLUE)], foreground=[("selected", "white")])
        style.configure("Treeview.Heading", background=SURFACE_HIGH, foreground=MUTED, relief="flat",
                        bordercolor=BORDER, font=("Segoe UI", 10, "bold"), padding=(6, 6))
        style.map("Treeview.Heading", background=[("active", "#323B4A")])

        style.configure("Vertical.TScrollbar", background=SURFACE_HIGH, troughcolor=BG, bordercolor=BG,
                        arrowcolor=MUTED, lightcolor=SURFACE_HIGH, darkcolor=SURFACE_HIGH)
        style.map("Vertical.TScrollbar", background=[("active", "#3A4454")])

    def _menu(self):
        # The native Windows menu bar can't be made dark, so this is a bar of menu buttons
        bar = ttk.Frame(self.root, style="Bar.TFrame", padding=(6, 2))
        bar.pack(fill="x")

        def menu(label, items):
            button = ttk.Menubutton(bar, text=label, style="Bar.TMenubutton")
            m = tk.Menu(button, tearoff=False)
            for text, command in items:
                m.add_command(label=text, command=command)
            button["menu"] = m
            button.pack(side="left")

        menu("Phone", [("Connect…", lambda: ConnectDialog(self)), ("Refresh now   F5", self.refresh)])
        menu("Help", [("How to use", self.show_help), ("Add desktop shortcut", self.add_shortcut)])

    def _toolbar(self):
        top = ttk.Frame(self.root, padding=(12, 10, 12, 4))
        top.pack(fill="x")
        ttk.Label(top, text="Account:", style="Big.TLabel").pack(side="left")
        self.account = ttk.Combobox(top, state="readonly", width=28)
        self.account.pack(side="left", padx=(6, 16))
        self.account.bind("<<ComboboxSelected>>", lambda e: self._account_changed())

        self.kind = tk.StringVar(value=self.config.get("kind", "INCOME"))
        for label, value in (("Received", "INCOME"), ("Sent", "EXPENSE"), ("All", "ALL")):
            ttk.Radiobutton(top, text=label, value=value, variable=self.kind, command=self.apply_filters).pack(side="left", padx=3)

        ttk.Label(top, text="Date:").pack(side="left", padx=(16, 4))
        self.day_filter = ttk.Combobox(top, state="readonly", width=12, values=self.DAY_FILTERS)
        self.day_filter.current(0)
        self.day_filter.pack(side="left")
        self.day_filter.bind("<<ComboboxSelected>>", lambda e: self._day_filter_changed())
        self.day_frame = ttk.Frame(top)
        ttk.Button(self.day_frame, text="◀", width=3, command=lambda: self._step_day(-1)).pack(side="left", padx=(6, 0))
        self.day = tk.StringVar(value=date.today().isoformat())
        day_entry = ttk.Entry(self.day_frame, textvariable=self.day, width=11)
        day_entry.pack(side="left", padx=2)
        day_entry.bind("<Return>", lambda e: self.apply_filters())
        day_entry.bind("<FocusOut>", lambda e: self.apply_filters())
        ttk.Button(self.day_frame, text="▶", width=3, command=lambda: self._step_day(1)).pack(side="left")

        ttk.Button(top, text="Refresh", command=self.refresh).pack(side="right")
        self.search = tk.StringVar()
        self.search.trace_add("write", lambda *a: self.apply_filters())
        ttk.Entry(top, textvariable=self.search, width=22).pack(side="right", padx=(4, 12))
        ttk.Label(top, text="Search:").pack(side="right")

        opts = ttk.Frame(self.root, padding=(12, 0, 12, 4))
        opts.pack(fill="x")
        self.hide_copied = tk.BooleanVar(value=self.config.get("hide_copied", False))
        ttk.Checkbutton(opts, text="Hide names I've already copied", variable=self.hide_copied,
                        command=self.apply_filters).pack(side="left")
        self.status = ttk.Label(opts, text="Not connected", foreground=MUTED)
        self.status.pack(side="right")
        self.sheet_label = ttk.Label(opts, text="", foreground=MUTED)
        self.sheet_label.pack(side="right", padx=16)

    def _table(self):
        frame = ttk.Frame(self.root, padding=(12, 0, 12, 0))
        frame.pack(fill="both", expand=True)
        self.tree = ttk.Treeview(frame, columns=[c[0] for c in self.COLUMNS], show="headings", selectmode="extended")
        for key, title, width, anchor in self.COLUMNS:
            self.tree.heading(key, text=title)
            self.tree.column(key, width=width, anchor=anchor, stretch=key in ("name", "message"))
        self.tree.tag_configure("copied", foreground="#5D6676")
        self.tree.tag_configure("expense", foreground="#F87171")
        self.tree.tag_configure("gap", foreground=AMBER)
        vs = ttk.Scrollbar(frame, orient="vertical", command=self.tree.yview)
        self.tree.configure(yscrollcommand=vs.set)
        self.tree.pack(side="left", fill="both", expand=True)
        vs.pack(side="right", fill="y")
        self.tree.bind("<Double-1>", self._double_click)
        self.tree.bind("<Button-3>", self._context_menu)
        self.tree.bind("<<TreeviewSelect>>", lambda e: self._update_summary())

        self.menu = tk.Menu(self.root, tearoff=False)
        self.menu.add_command(label="Copy name", command=lambda: self.copy_field("name"))
        self.menu.add_command(label="Copy amount", command=lambda: self.copy_field("amount"))
        self.menu.add_command(label="Copy number", command=lambda: self.copy_field("phone"))
        self.menu.add_command(label="Copy FT Id", command=lambda: self.copy_field("ftId"))
        self.menu.add_command(label="Copy row for Sheets", command=self.copy_rows)
        self.menu.add_separator()
        self.menu.add_command(label="Mark as copied", command=lambda: self.mark(True))
        self.menu.add_command(label="Mark as not copied", command=lambda: self.mark(False))

    def _bottom(self):
        bottom = ttk.Frame(self.root, padding=(12, 8, 12, 12))
        bottom.pack(fill="x")
        ttk.Button(bottom, text="Copy names", command=self.copy_names, style="Accent.TButton").pack(side="left")
        ttk.Button(bottom, text="Copy rows for Sheets", command=self.copy_rows).pack(side="left", padx=8)
        ttk.Button(bottom, text="Mark copied", command=lambda: self.mark(True)).pack(side="left")
        ttk.Button(bottom, text="Unmark", command=lambda: self.mark(False)).pack(side="left", padx=8)
        self.summary = ttk.Label(bottom, text="", style="Big.TLabel")
        self.summary.pack(side="right")
        self.toast = ttk.Label(bottom, text="", foreground=GREEN)
        self.toast.pack(side="right", padx=16)

    def _bind_keys(self):
        self.root.bind("<F5>", lambda e: self.refresh())
        self.tree.bind("<Control-c>", lambda e: self.copy_names())
        self.tree.bind("<Control-a>", lambda e: self.tree.selection_set(self.tree.get_children()))

    # --- background work

    def run_bg(self, fn, on_ok, on_err):
        def work():
            try:
                result = fn()
            except Exception as e:  # reported on the UI thread
                self.root.after(0, lambda e=e: on_err(e))
            else:
                self.root.after(0, lambda: on_ok(result))
        threading.Thread(target=work, daemon=True).start()

    # --- data

    def set_phone(self, phone, info):
        self.phone = phone
        self.failures = 0
        self._apply_info(info)
        self.refresh()

    def _apply_info(self, info):
        self.device = info.get("device", "")
        old_id = self.current_account_id() or self.config.get("account_id")
        self.accounts = info.get("accounts", [])
        names = []
        for a in self.accounts:
            sim = {"SIM1": " (SIM 1)", "SIM2": " (SIM 2)", "BOTH": " (both SIMs)"}.get(a.get("sim"), "")
            names.append(a["name"] + sim)
        self.account["values"] = names
        ids = [a["id"] for a in self.accounts]
        if old_id in ids:
            self.account.current(ids.index(old_id))
        elif self.accounts:
            linked = [i for i, a in enumerate(self.accounts) if a.get("sim") != "NONE"]
            self.account.current(linked[0] if linked else 0)

    def current_account_index(self):
        i = self.account.current()
        return i if 0 <= i < len(self.accounts) else None

    def current_account_id(self):
        i = self.current_account_index()
        return self.accounts[i]["id"] if i is not None else None

    def _account_changed(self):
        self.config.set(account_id=self.current_account_id())
        self.records = []
        self.apply_filters()
        self.refresh()

    def refresh(self):
        if not self.phone or self.loading:
            return
        self.loading = True
        phone = self.phone
        wanted = self.current_account_id() or self.config.get("account_id")

        def fetch():
            info = phone.info()
            ids = [a["id"] for a in info.get("accounts", [])]
            account = wanted if wanted in ids else next(
                (a["id"] for a in info.get("accounts", []) if a.get("sim") != "NONE"), ids[0] if ids else None)
            records = phone.transactions(account) if account is not None else []
            return info, account, records

        self.run_bg(fetch, self._loaded, self._load_failed)

    def _loaded(self, result):
        info, account, records = result
        self.loading = False
        self.failures = 0
        self._apply_info(info)
        if account != self.current_account_id():
            # The account changed while loading; fetch again for the new one
            self.refresh()
            return
        self.records = records
        self.gaps = balance_gaps(records)
        self.status.config(text=f"Connected to {self.device} ({self.phone.host}) • updated {datetime.now():%H:%M:%S}",
                           foreground=GREEN)
        self.apply_filters()
        self.sync_sheet()

    def sync_sheet(self):
        """Shows whether the phone has sent every received payment to the Google Sheet (the phone does the sending)."""
        if not self.phone:
            return

        def ok(status):
            pending = int(status.get("pending") or 0)
            last = str(status.get("last") or "")
            if not status.get("configured"):
                self.sheet_label.config(text="Sheet: the phone isn't sending payments to the sheet", foreground=RED)
            elif pending:
                text = f"Sheet: {pending} payment{'s' if pending != 1 else ''} waiting on the phone"
                if "Failed" in last:
                    reason = last.split("•")[-1].strip()
                    text += f" ({reason})"
                self.sheet_label.config(text=text, foreground=RED)
            else:
                self.sheet_label.config(text=f"Sheet: up to date ({datetime.now():%H:%M})", foreground=GREEN)

        def fail(e):
            self.sheet_label.config(text="", foreground=MUTED)  # the phone's app may be too old to report it

        self.run_bg(self.phone.sheet_status, ok, fail)

    def _load_failed(self, e):
        self.loading = False
        self.failures += 1
        if isinstance(e, AuthError):
            # Stop refreshing until a new PIN is entered
            self.phone = None
            self.status.config(text="Wrong PIN", foreground=RED)
            ConnectDialog(self, "The phone rejected the PIN. It may have been changed in the phone's Settings.")
            return
        self.status.config(text=str(e), foreground=RED)
        if self.failures == 2:
            # The phone may have a new address on the Wi-Fi; look for it
            self.run_bg(discover, self._rediscovered, lambda e: None)

    def _rediscovered(self, phones):
        if len(phones) == 1 and self.phone and phones[0][0] != self.phone.host:
            ip, port, _ = phones[0]
            self.phone = Phone(ip, port, self.phone.pin)
            self.config.set(host=ip, port=port)
            self.refresh()

    def _auto_refresh(self):
        if self.phone:
            self.refresh()
        self.root.after(REFRESH_MS, self._auto_refresh)

    # --- filters

    def _day_filter_changed(self):
        if self.day_filter.get() == self.DAY_FILTERS[-1]:
            self.day_frame.pack(side="left", after=self.day_filter)
        else:
            self.day_frame.pack_forget()
        self.apply_filters()

    def _step_day(self, delta):
        d = parse_day(self.day.get()) or date.today()
        self.day.set((d + timedelta(days=delta)).isoformat())
        self.apply_filters()

    def _date_range(self):
        today = date.today()
        choice = self.day_filter.get()
        if choice == "Today":
            return today, today
        if choice == "Yesterday":
            y = today - timedelta(days=1)
            return y, y
        if choice == "This week":
            return today - timedelta(days=today.weekday()), today
        if choice == "This month":
            return today.replace(day=1), today
        if choice == self.DAY_FILTERS[-1]:
            d = parse_day(self.day.get())
            return (d, d) if d else (None, None)
        return None, None

    def apply_filters(self):
        kind = self.kind.get()
        start, end = self._date_range()
        q = self.search.get().strip().lower()
        hide = self.hide_copied.get()
        self.config.data.update(kind=kind, hide_copied=hide)
        rows = []
        for r in self.records:
            if kind != "ALL" and r["type"] != kind:
                continue
            d = ms_to_dt(r["timestamp"]).date()
            if start and not (start <= d <= end):
                continue
            if hide and r["key"] in self.config.copied:
                continue
            if q and q not in " ".join((r["title"], r.get("phone", ""), r.get("senderMessage", ""), r.get("ftId", ""))).lower():
                continue
            rows.append(r)
        rows.sort(key=lambda r: r["timestamp"], reverse=True)
        self.visible = rows

        selected = set(self.tree.selection())
        self.tree.delete(*self.tree.get_children())
        for r in rows:
            copied = r["key"] in self.config.copied
            tags = ("copied",) if copied else (("expense",) if not r["income"] else ())
            gap = self.gaps.get(r["key"])
            if gap:
                tags += ("gap",)
            self.tree.insert("", "end", iid=r["key"], tags=tags, values=(
                "✓" if copied else "",
                ms_to_dt(r["timestamp"]).strftime("%Y-%m-%d %H:%M"),
                r["title"],
                money(r["amount"] + r.get("fee", 0)),
                money(r["balanceAfter"]) if r.get("balanceAfter") is not None else "",
                f"+{money(gap)}" if gap else "",
                r.get("phone", ""),
                r.get("senderMessage", ""),
                r.get("ftId", ""),
            ))
        keep = [k for k in selected if self.tree.exists(k)]
        if keep:
            self.tree.selection_set(keep)
        self._update_summary()

    def _update_summary(self):
        total = sum(r["amount"] + r.get("fee", 0) for r in self.visible)
        n_sel = len(self.tree.selection())
        text = f"{len(self.visible)} record{'s' if len(self.visible) != 1 else ''} • {money(total)} RWF"
        if n_sel:
            sel = [r for r in self.visible if r["key"] in set(self.tree.selection())]
            text += f"   |   {n_sel} selected • {money(sum(r['amount'] + r.get('fee', 0) for r in sel))} RWF"
        self.summary.config(text=text)

    # --- copying

    def _targets(self):
        """Selected rows, or every visible row when nothing is selected."""
        sel = set(self.tree.selection())
        return [r for r in self.visible if r["key"] in sel] if sel else list(self.visible)

    def copy(self, text):
        self.root.clipboard_clear()
        self.root.clipboard_append(text)
        self.root.update()

    def _flash(self, text):
        self.toast.config(text=text)
        self.root.after(4000, lambda: self.toast.config(text=""))

    def copy_names(self):
        rows = self._targets()
        if not rows:
            return
        # Oldest first, the order they'd be entered in the sheet
        rows.sort(key=lambda r: r["timestamp"])
        self.copy("\n".join(r["title"] for r in rows))
        self.mark(True, rows)
        self._flash(f"Copied {len(rows)} name{'s' if len(rows) != 1 else ''} – paste into your sheet")

    def copy_rows(self):
        rows = self._targets()
        if not rows:
            return
        rows.sort(key=lambda r: r["timestamp"])
        lines = ["\t".join((ms_to_dt(r["timestamp"]).strftime("%Y-%m-%d %H:%M"), r["title"], str(r["amount"] + r.get("fee", 0)),
                            r.get("phone", ""), r.get("ftId", ""))) for r in rows]
        self.copy("\n".join(lines))
        self.mark(True, rows)
        self._flash(f"Copied {len(rows)} row{'s' if len(rows) != 1 else ''} (date, name, amount, number, FT Id)")

    def copy_field(self, field):
        rows = self._targets()
        if not rows:
            return
        rows.sort(key=lambda r: r["timestamp"])
        value = (lambda r: r["title"]) if field == "name" else (lambda r: str(r.get(field, "")))
        self.copy("\n".join(value(r) for r in rows))
        if field == "name":
            self.mark(True, rows)
        self._flash("Copied")

    def mark(self, copied, rows=None):
        rows = rows if rows is not None else self._targets()
        for r in rows:
            (self.config.copied.add if copied else self.config.copied.discard)(r["key"])
        self.config.save()
        self.apply_filters()

    def _double_click(self, event):
        row = self.tree.identify_row(event.y)
        if row:
            self.tree.selection_set(row)
            self.copy_names()

    def _context_menu(self, event):
        row = self.tree.identify_row(event.y)
        if row and row not in self.tree.selection():
            self.tree.selection_set(row)
        self.menu.tk_popup(event.x_root, event.y_root)

    # --- other

    def _ensure_shortcut(self):
        """First run (or after the exe was moved): add the desktop shortcut."""
        if getattr(sys, "frozen", False) and self.config.get("shortcut_target") != sys.executable:
            def ok(done):
                if done:
                    self.config.set(shortcut_target=sys.executable)
            self.run_bg(create_desktop_shortcut, ok, lambda e: None)

    def add_shortcut(self):
        def ok(done):
            if done:
                self.config.set(shortcut_target=sys.executable)
                self._flash("Shortcut added to your desktop")
            else:
                messagebox.showinfo(APP, "Couldn't add the shortcut (only works from the .exe).", parent=self.root)
        self.run_bg(create_desktop_shortcut, ok, lambda e: None)

    def show_help(self):
        messagebox.showinfo(APP, (
            "• On the phone, turn on Settings → Share with PC. Keep the phone on the same Wi-Fi as this PC.\n"
            "• Pick an account at the top; only that account's SIM messages are shown.\n"
            "• Double-click a row to copy the name. Select several rows (Ctrl/Shift+click) and press "
            "Ctrl+C or \"Copy names\" to copy them one per line – paste into Google Sheets and each lands in its own row. "
            "With nothing selected, the buttons copy everything shown.\n"
            "• Copied rows get a ✓ and turn grey. Tick \"Hide names I've already copied\" to see only new ones.\n"
            "• The phone adds each received payment to your Google Sheet by itself. \"Sheet: up to date\" at the top "
            "means it has sent them all; in red, it shows what's still waiting on the phone."
        ), parent=self.root)

    def close(self):
        self.config.data["geometry"] = self.root.geometry()
        self.config.save()
        self.root.destroy()


def main():
    try:
        ctypes.windll.shcore.SetProcessDpiAwareness(1)
    except Exception:
        pass
    # Own taskbar identity, so Windows shows this app's icon rather than Python's
    try:
        ctypes.windll.shell32.SetCurrentProcessExplicitAppUserModelID("SpendingTracker.PC")
    except Exception:
        pass
    root = tk.Tk()
    set_icon(root)
    App(root)
    root.mainloop()


if __name__ == "__main__":
    main()
