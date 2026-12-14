#!/usr/bin/env python3
"""Build the OTP Valid website into ./dist.

Plain Python 3 standard library, no dependencies, no CI needed.

    python3 build.py                       # base URL from SITE_URL or the default below
    SITE_URL=https://otpvalid.example python3 build.py

The output in dist/ is a static site for GitHub Pages ("Deploy from a branch").
"""
import html
import json
import os
import re
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parent
SRC, CONTENT, DIST = ROOT / "src", ROOT / "content", ROOT / "dist"

SITE_URL = os.environ.get("SITE_URL", "https://otp-valid.com").rstrip("/")
CNAME = os.environ.get("CNAME", "otp-valid.com")
REPO = "https://github.com/zenfokus/otp-valid"
RELEASES = REPO + "/releases"
LATEST = REPO + "/releases/latest"
ISSUES = REPO + "/issues"
AS_OF = "2026-12-11"          # date of the comparison table and "last updated"
APP_LANGS = 41               # number of languages the app ships

# Website languages: code (URL + hreflang), html lang, direction, native name.
# English is served at the root (x-default). A language is built when content/i18n/<code>.json exists.
LANGS = [
    ("en", "en", "ltr", "English"), ("de", "de", "ltr", "Deutsch"), ("ar", "ar", "rtl", "العربية"),
    ("ast", "ast", "ltr", "Asturianu"), ("bg", "bg", "ltr", "Български"), ("ca", "ca", "ltr", "Català"),
    ("cs", "cs", "ltr", "Čeština"), ("da", "da", "ltr", "Dansk"), ("el", "el", "ltr", "Ελληνικά"),
    ("es", "es", "ltr", "Español"), ("et", "et", "ltr", "Eesti"), ("eu", "eu", "ltr", "Euskara"),
    ("fa", "fa", "rtl", "فارسی"), ("fi", "fi", "ltr", "Suomi"), ("fr", "fr", "ltr", "Français"),
    ("fy", "fy", "ltr", "Frysk"), ("gl", "gl", "ltr", "Galego"), ("he", "he", "rtl", "עברית"),
    ("hi", "hi", "ltr", "हिन्दी"), ("hu", "hu", "ltr", "Magyar"), ("id", "id", "ltr", "Bahasa Indonesia"),
    ("it", "it", "ltr", "Italiano"), ("ja", "ja", "ltr", "日本語"), ("kn", "kn", "ltr", "ಕನ್ನಡ"),
    ("ko", "ko", "ltr", "한국어"), ("lt", "lt", "ltr", "Lietuvių"), ("lv", "lv", "ltr", "Latviešu"),
    ("ml", "ml", "ltr", "മലയാളം"), ("nb", "nb", "ltr", "Norsk bokmål"), ("nl", "nl", "ltr", "Nederlands"),
    ("pl", "pl", "ltr", "Polski"), ("pt-br", "pt-BR", "ltr", "Português (Brasil)"), ("pt-pt", "pt-PT", "ltr", "Português (Portugal)"),
    ("ro", "ro", "ltr", "Română"), ("ru", "ru", "ltr", "Русский"), ("sk", "sk", "ltr", "Slovenčina"),
    ("sr", "sr", "ltr", "Српски"), ("sv", "sv", "ltr", "Svenska"), ("tr", "tr", "ltr", "Türkçe"),
    ("uk", "uk", "ltr", "Українська"), ("vi", "vi", "ltr", "Tiếng Việt"), ("zh-cn", "zh-CN", "ltr", "简体中文"),
    ("zh-tw", "zh-TW", "ltr", "繁體中文"),
]
DOC_LANGS = ("en", "de")      # languages with hand-written docs; others link to English docs
SHOT_LANGS = ("en", "de")     # languages with own screenshots; others use English ones
SECTIONS = ("start", "switch", "order", "safety")

e = lambda s: html.escape(str(s), quote=True)


def load_json(p):
    return json.loads(Path(p).read_text(encoding="utf-8"))


EN = load_json(CONTENT / "i18n" / "en.json")
ACTIVE = [l for l in LANGS if (CONTENT / "i18n" / f"{l[0]}.json").exists()]


def strings(code):
    s = dict(EN)
    s.update({k: v for k, v in load_json(CONTENT / "i18n" / f"{code}.json").items() if v != "" or k in ("machine_note", "docs_only_en")})
    return s


def prefix(code):
    return "" if code == "en" else code + "/"


def page_url(code, path=""):
    return f"{SITE_URL}/{prefix(code)}{path}"


def rel(depth):
    return "../" * depth or "./"


# ---------------------------------------------------------------- markdown (small subset)

def md_inline(t):
    t = e(t)
    t = re.sub(r"`([^`]+)`", r"<code>\1</code>", t)
    t = re.sub(r"\*\*([^*]+)\*\*", r"<strong>\1</strong>", t)
    t = re.sub(r"\[([^\]]+)\]\(([^)]+)\)", r'<a href="\2">\1</a>', t)
    return t


def slugify(t):
    s = re.sub(r"[^\w\s-]", "", t.lower(), flags=re.U).strip()
    return re.sub(r"[\s_]+", "-", s) or "s"


def md_to_html(text):
    out, toc, lines, i = [], [], text.split("\n"), 0
    while i < len(lines):
        ln = lines[i]
        if not ln.strip():
            i += 1
            continue
        if ln.startswith("```"):
            buf, i = [], i + 1
            while i < len(lines) and not lines[i].startswith("```"):
                buf.append(lines[i]); i += 1
            out.append("<pre><code>" + e("\n".join(buf)) + "</code></pre>"); i += 1
            continue
        m = re.match(r"(#{2,3}) (.+)", ln)
        if m:
            lvl, title = len(m.group(1)), m.group(2).strip()
            hid = slugify(title)
            if lvl == 2:
                toc.append((hid, title))
            out.append(f'<h{lvl} id="{hid}">{md_inline(title)}</h{lvl}>'); i += 1
            continue
        if re.match(r"[-*] ", ln) or re.match(r"\d+\. ", ln):
            tag = "ol" if re.match(r"\d+\. ", ln) else "ul"
            items = []
            while i < len(lines) and (re.match(r"[-*] ", lines[i]) or re.match(r"\d+\. ", lines[i])):
                item, i = re.sub(r"^([-*]|\d+\.) ", "", lines[i]), i + 1
                while i < len(lines) and lines[i].startswith("  ") and lines[i].strip():
                    item += " " + lines[i].strip(); i += 1   # indented continuation line
                items.append("<li>" + md_inline(item) + "</li>")
            out.append(f"<{tag}>" + "".join(items) + f"</{tag}>")
            continue
        if ln.startswith("> "):
            buf = []
            while i < len(lines) and lines[i].startswith("> "):
                buf.append(lines[i][2:]); i += 1
            out.append("<blockquote><p>" + md_inline(" ".join(buf)) + "</p></blockquote>")
            continue
        buf = []
        while i < len(lines) and lines[i].strip() and not re.match(r"(#{2,3} |```|[-*] |\d+\. |> )", lines[i]):
            buf.append(lines[i]); i += 1
        out.append("<p>" + md_inline(" ".join(buf)) + "</p>")
    return "\n".join(out), toc


def read_doc(p):
    raw = p.read_text(encoding="utf-8")
    m = re.match(r"---\n(.*?)\n---\n(.*)", raw, re.S)
    meta = {}
    for ln in m.group(1).split("\n"):
        k, _, v = ln.partition(":")
        meta[k.strip()] = v.strip()
    meta["order"] = int(meta.get("order", 99))
    meta["slug"] = p.stem
    meta["body"] = m.group(2).strip()
    meta["steps"] = [s.strip() for s in meta.get("summary", "").split("|") if s.strip()]
    return meta


def docs_for(code):
    d = CONTENT / "docs" / code
    docs = sorted((read_doc(p) for p in d.glob("*.md")), key=lambda x: (SECTIONS.index(x["section"]), x["order"]))
    return docs


# ---------------------------------------------------------------- shared pieces

LOGO = ('<svg width="{s}" height="{s}" viewBox="0 0 108 108" aria-hidden="true"><rect width="108" height="108" rx="24" fill="#1C1F22"/>'
        '<g fill="none" stroke="#6FA3D8" stroke-linecap="round" stroke-linejoin="round"><path d="M79 40 V30 L54 21 L29 30 V52 C29 69 39 81 54 87 C66 82 75 73 78 62" stroke-width="11"/>'
        '<circle cx="54" cy="44" r="7" stroke-width="5.5"/><path d="M54 51 V70 M54 61 H60 M54 67.5 H59" stroke-width="5.5"/></g></svg>')
ICON = {
    "globe": '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" aria-hidden="true"><circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3c2.5 2.7 3.8 5.7 3.8 9s-1.3 6.3-3.8 9c-2.5-2.7-3.8-5.7-3.8-9S9.5 5.7 12 3z"/></svg>',
    "caret": '<svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" aria-hidden="true"><path d="M6 9l6 6 6-6"/></svg>',
    "check": '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="#2E7D4F" stroke-width="3" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 12l5 5L20 7"/></svg>',
    "folder": '<svg width="{s}" height="{s}" viewBox="0 0 24 24" fill="none" stroke="#93B4D6" stroke-width="1.8" stroke-linejoin="round" aria-hidden="true"><path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/></svg>',
    "lock": '<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="#93B4D6" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="5" y="11" width="14" height="10" rx="2"/><path d="M8 11V7a4 4 0 0 1 8 0v4"/></svg>',
    "down": '<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="#93B4D6" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 3v12M7 10l5 5 5-5M4 21h16"/></svg>',
    "backup": '<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="#93B4D6" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M7 18a5 5 0 1 1 1-9.9A6 6 0 0 1 19 10a4 4 0 0 1-1 8z"/><path d="M12 11v6M9.5 13.5 12 11l2.5 2.5"/></svg>',
    "theme": '<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="#93B4D6" stroke-width="1.8" aria-hidden="true"><circle cx="12" cy="12" r="9"/><path d="M12 3a9 9 0 0 1 0 18z" fill="#93B4D6"/></svg>',
    "image": '<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="#93B4D6" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="3" y="4" width="18" height="16" rx="3"/><circle cx="9" cy="10" r="2"/><path d="m21 16-5-5-9 9"/></svg>',
    "code": '<svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="#93B4D6" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m8 8-4 4 4 4M16 8l4 4-4 4"/></svg>',
    "star": '<svg class="st" width="30" height="30" viewBox="0 0 24 24" fill="#E3B341" aria-hidden="true"><path d="M12 2.8l2.8 5.8 6.4.9-4.6 4.5 1.1 6.4L12 17.4l-5.7 3 1.1-6.4-4.6-4.5 6.4-.9z"/></svg>',
    "github": '<svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M12 .5C5.7.5.5 5.7.5 12c0 5.1 3.3 9.4 7.9 10.9.6.1.8-.2.8-.6v-2c-3.2.7-3.9-1.5-3.9-1.5-.5-1.3-1.3-1.7-1.3-1.7-1-.7.1-.7.1-.7 1.2.1 1.8 1.2 1.8 1.2 1 1.8 2.8 1.3 3.5 1 .1-.8.4-1.3.7-1.6-2.6-.3-5.3-1.3-5.3-5.7 0-1.3.5-2.3 1.2-3.1-.1-.3-.5-1.5.1-3.1 0 0 1-.3 3.2 1.2a11 11 0 0 1 5.8 0c2.2-1.5 3.2-1.2 3.2-1.2.6 1.6.2 2.8.1 3.1.8.8 1.2 1.8 1.2 3.1 0 4.4-2.7 5.4-5.3 5.7.4.4.8 1.1.8 2.2v3.3c0 .4.2.7.8.6 4.6-1.5 7.9-5.8 7.9-10.9C23.5 5.7 18.3.5 12 .5z"/></svg>',
    "back": '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M15 6l-6 6 6 6"/></svg>',
    "search": '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="#9AA3AD" stroke-width="2" stroke-linecap="round" aria-hidden="true"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg>',
}
RING = ('<svg class="ring" width="{s}" height="{s}" viewBox="0 0 20 20" aria-hidden="true"><circle cx="10" cy="10" r="7" fill="none" stroke="#22262A" stroke-width="3"/>'
        '<circle class="p" cx="10" cy="10" r="7" fill="none" stroke="#93B4D6" stroke-width="3" stroke-dasharray="44" stroke-dashoffset="0"/></svg>')


def head(code, t, title, desc, path, depth, alternates, jsonld, kind="website"):
    r = rel(depth)
    alt = "".join(f'<link rel="alternate" hreflang="{hl}" href="{e(u)}">' for hl, u in alternates)
    if any(hl == "en" for hl, _ in alternates):
        alt += f'<link rel="alternate" hreflang="x-default" href="{e(dict(alternates)["en"])}">'
    og_locale = dict((l[0], l[1]) for l in LANGS)[code].replace("-", "_")
    ld = "".join(f'<script type="application/ld+json">{json.dumps(x, ensure_ascii=False)}</script>' for x in jsonld)
    return f"""<!doctype html>
<html lang="{e(dict((l[0], l[1]) for l in LANGS)[code])}" dir="{dict((l[0], l[2]) for l in LANGS)[code]}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{e(title)}</title>
<meta name="description" content="{e(desc)}">
<link rel="canonical" href="{e(page_url(code, path))}">
{alt}
<meta name="theme-color" content="#000000">
<meta name="color-scheme" content="dark">
<meta property="og:type" content="{kind}">
<meta property="og:site_name" content="OTP Valid">
<meta property="og:title" content="{e(title)}">
<meta property="og:description" content="{e(desc)}">
<meta property="og:url" content="{e(page_url(code, path))}">
<meta property="og:image" content="{SITE_URL}/img/og.png">
<meta property="og:image:width" content="1200"><meta property="og:image:height" content="630">
<meta property="og:locale" content="{og_locale}">
<meta name="twitter:card" content="summary_large_image">
<link rel="icon" href="{r}img/favicon.svg" type="image/svg+xml">
<link rel="icon" href="{r}img/favicon-32.png" sizes="32x32" type="image/png">
<link rel="apple-touch-icon" href="{r}img/apple-touch-icon.png">
<link rel="preload" href="{r}fonts/inter-latin-wght-normal.woff2" as="font" type="font/woff2" crossorigin>
<link rel="stylesheet" href="{r}css/fonts.css">
<link rel="stylesheet" href="{r}css/site.css">
{ld}
</head>
<body>
<a class="skip" href="#main">{e(t['skip'])}</a>
"""


def lang_menu(code, t, depth, path_for):
    cur = dict((l[0], l[3]) for l in LANGS)[code]
    items = "".join(
        f'<a href="{rel(depth)}{prefix(c)}{path_for(c)}" hreflang="{hl}" lang="{hl}"{" aria-current=\"page\"" if c == code else ""}>{e(n)}</a>'
        for c, hl, _, n in ACTIVE)
    short = code.split("-")[0].upper() if code not in ("zh-cn", "zh-tw", "pt-br", "pt-pt") else code.upper()
    return (f'<details class="lang"><summary aria-label="{e(t["lang_label"])}: {e(cur)}">{ICON["globe"]}{e(short)}{ICON["caret"]}</summary>'
            f'<nav class="lang-panel" aria-label="{e(t["lang_label"])}">{items}</nav></details>')


def nav(code, t, depth, path_for, home=True):
    r = rel(depth)
    home_href = r + prefix(code)
    docs_code = code if code in DOC_LANGS else "en"
    docs_href = r + prefix(docs_code) + "docs/"
    anchor = (lambda a: "#" + a) if home else (lambda a: home_href + "#" + a)
    return f"""<header class="hdr"><nav class="nav" aria-label="OTP Valid">
<a class="brand" href="{home_href}">{LOGO.format(s=30)}OTP Valid</a>
<div class="nav-links"><a href="{anchor('views')}">{e(t['nav_views'])}</a><a href="{anchor('tour')}">{e(t['nav_tour'])}</a><a href="{anchor('demo')}">{e(t['nav_demo'])}</a><a href="{anchor('compare')}">{e(t['nav_compare'])}</a><a href="{docs_href}">{e(t['nav_docs'])}</a></div>
<div class="nav-end">{lang_menu(code, t, depth, path_for)}<a class="btn btn-p" href="{LATEST}">{e(t['nav_download'])}</a></div>
</nav></header>
"""


def footer(code, t, depth):
    r = rel(depth)
    dc = code if code in DOC_LANGS else "en"
    d = r + prefix(dc) + "docs/"
    home = r + prefix(code)
    note = f'<p class="mnote">{e(t["machine_note"])}</p>' if t.get("machine_note") else ""
    return f"""<footer class="ftr">
<div class="ftr-in">
<div class="ftr-brand"><p class="brand">{LOGO.format(s=28)}OTP Valid</p><p>{e(t['ft_tagline'])}</p></div>
<div><h2>{e(t['ft_app'])}</h2><ul><li><a href="{LATEST}">{e(t['ft_download'])}</a></li><li><a href="{RELEASES}">{e(t['ft_releases'])}</a></li><li><a href="{REPO}">{e(t['ft_source'])}</a></li><li><a href="{RELEASES}">{e(t['ft_changelog'])}</a></li></ul></div>
<div><h2>{e(t['ft_switch'])}</h2><ul><li><a href="{d}otp-auth/">{e(t['ft_from_otpauth'])}</a></li><li><a href="{d}aegis/">{e(t['ft_from_aegis'])}</a></li><li><a href="{d}google-authenticator/">{e(t['ft_from_google'])}</a></li><li><a href="{d}other-apps/">{e(t['ft_from_other'])}</a></li><li><a href="{r}{prefix(dc)}vs/">{e(t['ft_compare'])}</a></li></ul></div>
<div><h2>{e(t['ft_help'])}</h2><ul><li><a href="{d}">{e(t['ft_docs'])}</a></li><li><a href="{home}#faq">{e(t['ft_faq'])}</a></li><li><a href="{d}backups/">{e(t['ft_backups'])}</a></li><li><a href="{ISSUES}">{e(t['ft_bug'])}</a></li></ul></div>
<div><h2>{e(t['ft_legal'])}</h2><ul><li><a href="{r}{prefix(dc)}privacy/">{e(t['ft_privacy'])}</a></li><li><a href="{REPO}/blob/main/LICENSE">{e(t['ft_license'])}</a></li></ul></div>
</div>
{note}
<div class="ftr-bot"><span>{e(t['ft_trademark'])}</span><span>© 2026 OTP Valid · GPL-3.0</span></div>
</footer>
<script src="{r}js/site.js" defer></script>
</body>
</html>
"""


# ---------------------------------------------------------------- comparison data

APPS = ["OTP Valid", "Aegis", "FreeOTP+", "2FAS", "Ente Auth", "Google Authenticator"]
CMP = [  # row key, values per app (i18n key or literal prefixed with "=")
    ("cmp_r_oss", ["=GPL-3.0", "=GPL-3.0", "=Apache-2.0", "=GPL-3.0", "=AGPL-3.0", "v_no"]),
    ("cmp_r_folders", ["v_folders", "v_groups", "v_categories", "v_groups", "v_tags", "v_no"]),
    ("cmp_r_pin", ["v_yes", "v_favorites", "v_na", "v_na", "v_yes", "v_na"]),
    ("cmp_r_next", ["v_yes", "v_no", "v_na", "v_na", "v_yes", "v_na"]),
    ("cmp_r_enc", ["v_yes", "v_yes", "v_yes", "v_yes", "v_yes", "v_na"]),
    ("cmp_r_noacc", ["v_yes", "v_yes", "v_yes", "v_yes", "v_offline_mode", "v_yes"]),
    ("cmp_r_sync", ["v_local_backup", "v_local_backup", "v_drive_export", "v_optional", "v_e2e", "v_google"]),
    ("cmp_r_platforms", ["=Android", "=Android", "=Android", "=Android, iOS", "v_mobile_desktop", "=Android, iOS"]),
]
SOURCES = [
    ("Aegis", "https://github.com/beemdevelopment/aegis"),
    ("FreeOTP+", "https://f-droid.org/packages/org.liberty.android.freeotpplus/"),
    ("2FAS", "https://openalternative.co/2fas"),
    ("Ente Auth", "https://ente.com/auth/"),
]


def cmp_table(t):
    th = "".join(f'<th scope="col"{" class=\"us\"" if i == 0 else ""}>{e(a)}</th>' for i, a in enumerate(APPS))
    rows = ""
    for key, vals in CMP:
        cells = "".join(f'<td{" class=\"us\"" if i == 0 else ""}>{e(v[1:] if v.startswith("=") else t[v])}</td>' for i, v in enumerate(vals))
        rows += f'<tr><th scope="row">{e(t[key])}</th>{cells}</tr>'
    return f'<div class="tbl rv"><table class="cmp"><thead><tr><th scope="col">{e(t["cmp_feature"])}</th>{th}</tr></thead><tbody>{rows}</tbody></table></div>'


# ---------------------------------------------------------------- landing page

def demo_data(t):
    return {
        "t": {k: t[k] for k in ("d_copy", "d_copied", "d_pin", "d_unpin", "d_pin_done", "d_unpin_done", "d_title_search", "d_hits", "d_nohits", "d_accounts", "d_pinned", "d_folders")},
        "pinned": ["Acme Cloud", "Contoso Mail"],
        "folders": [
            {"name": t["f_work"], "items": [["Acme Cloud", "alex@example.com"], ["Northwind", "team@example.org"], ["Fabrikam VPN", "alex"], ["Litware CRM", "alex@example.com"], ["Proseware Git", "alexm"], ["Tailspin Tickets", "alex@example.com"]]},
            {"name": t["f_clients"], "items": [["Contoso Mail", "alex@example.org"], ["Woodgrove Bank", "client-0142"], ["Coho Winery", "shop@example.net"], ["Wingtip Toys", "admin"], ["Relecloud", "alex@example.com"], ["Adventure Works", "ops@example.com"], ["Lucerne Publishing", "editor"]]},
            {"name": t["f_servers"], "items": [["Server 01", "root"], ["Server 02", "root"], ["NAS", "admin"], ["Router", "admin"], ["Monitoring", "alex"], ["Mail server", "postmaster"]]},
            {"name": t["f_personal"], "items": [["Fourth Coffee", "alex@example.com"], ["Alpine Ski House", "alex"], ["Wide World Bank", "****4711"], ["Blue Yonder Air", "alex@example.com"]]},
        ],
    }


def landing(code, t):
    depth = 0 if code == "en" else 1
    r = rel(depth)
    sl = code if code in SHOT_LANGS else "en"
    shot = lambda n: f"{r}img/screens/{sl}/{n}.webp"
    alternates = [(hl, page_url(c)) for c, hl, _, _ in ACTIVE]
    faq = [(t[f"faq{i}_q"], t[f"faq{i}_a"]) for i in range(1, 6)]
    jsonld = [
        {"@context": "https://schema.org", "@type": "SoftwareApplication", "name": "OTP Valid", "url": page_url(code),
         "description": t["meta_desc"], "applicationCategory": "SecurityApplication", "operatingSystem": "Android 6.0+",
         "offers": {"@type": "Offer", "price": "0", "priceCurrency": "EUR"}, "license": "https://www.gnu.org/licenses/gpl-3.0.html",
         "downloadUrl": LATEST, "codeRepository": REPO, "image": f"{SITE_URL}/img/og.png", "inLanguage": [l[1] for l in ACTIVE],
         "isBasedOn": {"@type": "SoftwareApplication", "name": "Aegis Authenticator", "url": "https://github.com/beemdevelopment/aegis"},
         "featureList": [t["tab_folder"], t["cmp_r_pin"], t["tab_search"], t["cmp_r_next"], t["feat1_t"], t["feat2_t"], t["feat3_t"]]},
        {"@context": "https://schema.org", "@type": "FAQPage", "inLanguage": dict((l[0], l[1]) for l in LANGS)[code],
         "mainEntity": [{"@type": "Question", "name": q, "acceptedAnswer": {"@type": "Answer", "text": a}} for q, a in faq]},
        {"@context": "https://schema.org", "@type": "WebSite", "name": "OTP Valid", "url": SITE_URL + "/", "inLanguage": dict((l[0], l[1]) for l in LANGS)[code]},
    ]
    tabs = [("vault", "01-vault"), ("folder", "02-folder"), ("account", "03-account-sheet"), ("search", "04-search"), ("import", "05-import"), ("light", "06-vault-light")]
    tab_btns = "".join(
        f'<button type="button" role="tab" id="tab-{k}" aria-controls="view-panel" aria-selected="{"true" if i == 0 else "false"}" tabindex="{0 if i == 0 else -1}" data-text="{e(t["tabtext_" + k])}"{" data-light" if k == "light" else ""}>{e(t["tab_" + k])}</button>'
        for i, (k, _) in enumerate(tabs))
    tab_imgs = "".join(
        f'<img src="{shot(f)}" alt="{e(t["alt_" + k])}" width="640" height="1428" loading="lazy" decoding="async"{" class=\"on\"" if i == 0 else ""}>'
        for i, (k, f) in enumerate(tabs))
    feats = [("down", 1), ("lock", 2), ("backup", 3), ("theme", 4), ("image", 5), ("code", 6)]
    feat_html = "".join(f'<article class="card rv">{ICON[ic]}<h3>{e(t[f"feat{n}_t"])}</h3><p>{e(t[f"feat{n}_p"])}</p></article>' for ic, n in feats)
    faq_html = "".join(f'<details{" open" if i == 0 else ""}><summary>{e(q)}</summary><p>{e(a)}</p></details>' for i, (q, a) in enumerate(faq))
    sources = " · ".join(f'<a href="{u}">{e(n)}</a>' for n, u in SOURCES)
    dc = code if code in DOC_LANGS else "en"
    docs = r + prefix(dc) + "docs/"
    out = head(code, t, t["meta_title"], t["meta_desc"], "", depth, alternates, jsonld)
    out += nav(code, t, depth, lambda c: "")
    out += f"""<main id="main">
<section class="hero">
<div class="hero-grid" aria-hidden="true" data-depth="-8"></div>
<div class="hero-glow layer" aria-hidden="true" data-depth="-24"><div class="blob blob1"></div><div class="blob blob2"></div></div>
<div class="hero-in">
<div class="hero-copy">
<h1>{e(t['hero_h1a'])}<br><span class="shine">{e(t['hero_h1b'])}</span></h1>
<p class="lead">{e(t['hero_sub'])}</p>
<div class="ctas" id="download"><a class="btn btn-p" href="{LATEST}">{e(t['cta_download'])}</a><a class="btn btn-s" href="#demo">{e(t['cta_try'])}</a></div>
<p class="meta">{e(t['hero_meta'])}</p>
</div>
<div class="stage">
<div class="layer l-phone" data-depth="14" data-rot="8" style="transform:perspective(1400px) rotateY(-14deg) rotateX(6deg)"><div class="bob"><div class="phone"><div class="scr"><img src="{shot('01-vault')}" alt="{e(t['alt_vault'])}" width="640" height="1428" fetchpriority="high"></div></div></div></div>
<div class="layer l-card" data-depth="34"><div class="bob2"><div class="codecard" aria-hidden="true"><div class="who">Acme Cloud · alex@example.com</div>
<div class="codes mono"><span class="now" data-code="1">000 000</span><span class="nx" data-code="1" data-next data-near>000 000</span></div>
<div class="row"><span data-left="{e(t['card_left'])}"></span><span class="nxl" data-near>{e(t['card_next'])}</span></div></div></div></div>
<div class="layer l-badge" data-depth="46" aria-hidden="true"><div class="bob3"><div class="toastchip">{ICON['check']}{e(t['badge_copied'])}</div></div></div>
<div class="layer l-folder" data-depth="26" aria-hidden="true"><div class="bob4"><div class="folderchip">{ICON['folder'].format(s=16)}{e(t['f_servers'])} <span style="color:#9AA3AD">7</span></div></div></div>
</div>
</div>
</section>

<section class="sec" aria-label="{e(t['stats_label'])}"><div class="wrap" style="padding:0"><dl class="stats rv">
<div><dt>{e(t['stat_langs'])}</dt><dd>{APP_LANGS}</dd></div><div><dt>{e(t['stat_trackers'])}</dt><dd>0</dd></div><div><dt>{e(t['stat_accounts'])}</dt><dd>0</dd></div><div><dt>{e(t['stat_price'])}</dt><dd>0 €</dd></div><div><dt>{e(t['stat_oss'])}</dt><dd>GPL-3.0</dd></div>
</dl></div></section>

<section id="views" class="views" aria-labelledby="views-h" data-views>
<h2 id="views-h" class="h2 rv">{e(t['views_h2a'])}<br><span class="dim">{e(t['views_h2b'])}</span></h2>
<div class="tabs" role="tablist" aria-label="{e(t['views_tabs_label'])}">{tab_btns}</div>
<div class="vstage" id="view-panel" role="tabpanel"><div class="vglow" aria-hidden="true"></div><div class="phone"><div class="scr">{tab_imgs}</div></div></div>
<p class="tabtext" aria-live="polite">{e(t['tabtext_vault'])}</p>
</section>

<section id="tour" class="tour" aria-labelledby="tour-h">
<div class="tour-in">
<div class="tour-copy">
<h2 id="tour-h" class="h2">{e(t['tour_h2a'])}<br>{e(t['tour_h2b'])}<br><span class="dim">{e(t['tour_h2c'])}</span></h2>
<div class="bar" aria-hidden="true"><i></i></div>
<div class="steps">
<div class="t1"><h3>{e(t['tour1_t'])}</h3><p>{e(t['tour1_p'])}</p></div>
<div class="t2"><h3>{e(t['tour2_t'])}</h3><p>{e(t['tour2_p'])}</p></div>
<div class="t3"><h3>{e(t['tour3_t'])}</h3><p>{e(t['tour3_p'])}</p></div>
</div>
</div>
<div class="tour-phone"><div class="phone tp" style="width:320px"><div class="scr">
<img class="s1" src="{shot('01-vault')}" alt="{e(t['alt_vault'])}" width="640" height="1428" loading="lazy">
<img class="s2" src="{shot('02-folder')}" alt="{e(t['alt_folder'])}" width="640" height="1428" loading="lazy">
<img class="s3" src="{shot('03-account-sheet')}" alt="{e(t['alt_account'])}" width="640" height="1428" loading="lazy">
</div></div></div>
</div>
</section>

<section id="demo" class="demo" aria-labelledby="demo-h">
<div class="vglow" aria-hidden="true" style="width:900px;height:900px"></div>
<div class="demo-in">
<div class="demo-copy rv">
<p class="eyebrow">{e(t['demo_eyebrow'])}</p>
<h2 id="demo-h" class="h2">{e(t['demo_h2a'])}<br><span class="dim">{e(t['demo_h2b'])}</span></h2>
<ol><li>{e(t['demo_s1'])}</li><li>{e(t['demo_s2'])}</li><li>{e(t['demo_s3'])}</li><li>{e(t['demo_s4'])}</li></ol>
<p class="meta">{e(t['demo_note'])}</p>
</div>
<div class="dphone"><div class="dscr">
<div class="dtop"><button type="button" class="ibtn dback" aria-label="{e(t['d_back'])}" hidden>{ICON['back']}</button>
<label class="dsearch">{ICON['search']}<span class="sr">{e(t['d_search'])}</span><input type="search" placeholder="{e(t['d_search'])}" autocomplete="off"></label></div>
<div class="dtitle" aria-live="polite">Vault</div>
<div class="dlist"></div>
<div class="dfoot">{RING.format(s=14)}<span data-left="{e(t['d_new_in'])}"></span></div>
<div class="dtoast" role="status"><div class="toastchip">{ICON['check']}<span></span></div></div>
</div></div>
<script type="application/json" id="demo-data">{json.dumps(demo_data(t), ensure_ascii=False)}</script>
</div>
</section>

<section class="sec" aria-labelledby="facts-h"><div class="wrap" style="padding:0"><div class="facts rv">
<div style="flex:2 1 520px"><h2 id="facts-h" class="eyebrow">{e(t['facts_h'])}</h2><p>{e(t['facts_p'])}</p></div>
<dl><div><dt>{e(t['fact_platform'])}</dt><dd>Android 6.0+</dd></div><div><dt>{e(t['fact_license'])}</dt><dd>GPL-3.0</dd></div><div><dt>{e(t['fact_price'])}</dt><dd>{e(t['fact_price_v'])}</dd></div><div><dt>{e(t['fact_methods'])}</dt><dd>TOTP, HOTP, Steam</dd></div></dl>
</div></div></section>

<section class="sec" aria-labelledby="feat-h"><div class="wrap" style="padding:0">
<h2 id="feat-h" class="h2 rv">{e(t['feat_h'])}</h2>
<div class="grid3">{feat_html}</div>
</div></section>

<section class="sec" aria-labelledby="priv-h"><div class="wrap" style="padding:0"><div class="privacy rv">
<svg class="bg" viewBox="0 0 108 108" aria-hidden="true"><path d="M79 40 V30 L54 21 L29 30 V52 C29 69 39 81 54 87 C66 82 75 73 78 62" fill="none" stroke="#6FA3D8" stroke-width="11" stroke-linecap="round" stroke-linejoin="round"/></svg>
<h2 id="priv-h" class="h2" style="position:relative">{e(t['priv_h'])}</h2>
<p>{e(t['priv_p'])}</p>
<a href="{r}{prefix(dc)}privacy/">{e(t['priv_link'])}</a>
</div></div></section>

<section id="compare" class="sec" aria-labelledby="cmp-h"><div class="wrap" style="padding:0">
<h2 id="cmp-h" class="h2 rv">{e(t['cmp_h'])}</h2>
<p class="lead mt">{e(t['cmp_sub'].replace('{date}', AS_OF))}</p>
{cmp_table(t)}
<p class="note">{e(t['cmp_na_note'])} {e(t['cmp_sources'])}: {sources}</p>
<div class="importbar rv">{ICON['down']}<p>{e(t['cmp_import'])}</p><a href="{docs}other-apps/">{e(t['cmp_import_link'])}</a></div>
<p class="note">{e(t['cmp_disclaimer'])} <a href="{r}{prefix(dc)}vs/">{e(t['vs_detail'])}</a></p>
</div></section>

<section id="faq" class="sec" aria-labelledby="faq-h"><div class="faq">
<h2 id="faq-h" class="h2 rv">{e(t['faq_h'])}</h2>
{faq_html}
</div></section>

<section class="sec"><div class="wrap" style="padding:0"><div class="star rv">{ICON['star']}<p>{e(t['star_p'])}</p><a class="btn btn-w" href="{REPO}">{ICON['github']}{e(t['star_btn'])}</a></div></div></section>

<section class="final" aria-labelledby="final-h">
<div class="glow" aria-hidden="true"></div>
<div style="position:relative">{LOGO.format(s=96)}</div>
<h2 id="final-h">{e(t['cta_ha'])}<br><span class="shine">{e(t['cta_hb'])}</span></h2>
<div class="ctas"><a class="btn btn-p" href="{LATEST}">{e(t['cta_download'])}</a><a class="btn btn-s" href="{docs}">{e(t['cta_docs'])}</a></div>
<p class="meta">{e(t['cta_meta'])}</p>
</section>
</main>
"""
    out += footer(code, t, depth)
    return out


# ---------------------------------------------------------------- docs

def doc_page(code, t, docs, i):
    d = docs[i]
    depth = (0 if code == "en" else 1) + 2
    r = rel(depth)
    body, toc = md_to_html(d["body"])
    sl = code if code in SHOT_LANGS else "en"
    if d.get("image"):
        img = f'<img src="{r}img/screens/{sl}/{d["image"]}.webp" alt="{e(d["title"])}" width="640" height="1428" loading="lazy">'
        # put the screenshot after the first h2 section's first paragraph block
        body = body.replace("</p>", "</p>" + img, 1) if "</p>" in body else body + img
    alternates = [(dict((l[0], l[1]) for l in LANGS)[c], page_url(c, f"docs/{d['slug']}/")) for c in DOC_LANGS if (CONTENT / "docs" / c / f"{d['slug']}.md").exists()]
    crumbs_url = page_url(code, "docs/")
    jsonld = [
        {"@context": "https://schema.org", "@type": "TechArticle", "headline": d["title"], "description": d["description"],
         "inLanguage": dict((l[0], l[1]) for l in LANGS)[code], "dateModified": AS_OF, "url": page_url(code, f"docs/{d['slug']}/"),
         "about": {"@type": "SoftwareApplication", "name": "OTP Valid", "operatingSystem": "Android"}},
        {"@context": "https://schema.org", "@type": "BreadcrumbList", "itemListElement": [
            {"@type": "ListItem", "position": 1, "name": "OTP Valid", "item": page_url(code)},
            {"@type": "ListItem", "position": 2, "name": t["docs_title"], "item": crumbs_url},
            {"@type": "ListItem", "position": 3, "name": d["nav"], "item": page_url(code, f"docs/{d['slug']}/")}]},
    ]
    if d["steps"]:
        jsonld.append({"@context": "https://schema.org", "@type": "HowTo", "name": d["title"], "inLanguage": dict((l[0], l[1]) for l in LANGS)[code],
                       "step": [{"@type": "HowToStep", "position": n + 1, "text": s} for n, s in enumerate(d["steps"])]})
    out = head(code, t, f"{d['title']} | OTP Valid Docs", d["description"], f"docs/{d['slug']}/", depth, alternates, jsonld, "article")
    out += nav(code, t, depth, lambda c: f"docs/{d['slug']}/" if c in DOC_LANGS else "", home=False)
    side = ""
    for sec in SECTIONS:
        side += f'<h2>{e(t["sec_" + sec])}</h2>' + "".join(
            f'<a href="{r}{prefix(code)}docs/{x["slug"]}/"{" aria-current=\"page\"" if x is d else ""}>{e(x["nav"])}</a>' for x in docs if x["section"] == sec)
    steps = ""
    if d["steps"]:
        steps = f'<div class="summary"><h2>{e(t["facts_h"]).upper()}</h2><ol>' + "".join(f"<li>{md_inline(s)}</li>" for s in d["steps"]) + "</ol></div>"
    toc_html = ""
    if toc:
        toc_html = f'<aside class="toc" aria-labelledby="toc-h"><h2 id="toc-h">{e(t["docs_on_page"]).upper()}</h2><ul>' + "".join(f'<li><a href="#{h}">{e(x)}</a></li>' for h, x in toc) + "</ul></aside>"
    prev_ = f'<a href="{r}{prefix(code)}docs/{docs[i-1]["slug"]}/"><small>{e(t["docs_prev"])}</small>{e(docs[i-1]["nav"])}</a>' if i > 0 else ""
    next_ = f'<a class="nx" href="{r}{prefix(code)}docs/{docs[i+1]["slug"]}/"><small>{e(t["docs_next"])}</small>{e(docs[i+1]["nav"])}</a>' if i < len(docs) - 1 else ""
    edit = f"{REPO}/edit/main/page/content/docs/{code}/{d['slug']}.md"
    out += f"""<main id="main" class="docs">
<nav class="dside" aria-label="{e(t['docs_title'])}">{side}</nav>
<article class="article">
<p class="crumbs"><a href="{r}{prefix(code)}">OTP Valid</a> / <a href="{r}{prefix(code)}docs/">{e(t['docs_title'])}</a> / {e(d['nav'])}</p>
<h1>{e(d['title'])}</h1>
<p class="lead">{e(d['description'])}</p>
{steps}
<div class="prose">{body}</div>
<div class="dmeta"><span>{e(t['docs_updated'])}: <time datetime="{AS_OF}">{AS_OF}</time></span><a href="{edit}">{e(t['docs_edit'])}</a><a href="{r}{prefix(code)}docs/{d['slug']}.md">Markdown</a></div>
<div class="pn">{prev_}{next_}</div>
</article>
{toc_html}
</main>
"""
    out += footer(code, t, depth)
    return out


def docs_index(code, t, docs):
    depth = (0 if code == "en" else 1) + 1
    r = rel(depth)
    alternates = [(dict((l[0], l[1]) for l in LANGS)[c], page_url(c, "docs/")) for c in DOC_LANGS]
    title = f"{t['docs_title']} | OTP Valid"
    desc = t["meta_desc"]
    out = head(code, t, title, desc, "docs/", depth, alternates, [])
    out += nav(code, t, depth, lambda c: "docs/" if c in DOC_LANGS else "", home=False)
    cards = ""
    for sec in SECTIONS:
        items = "".join(f'<a class="card" href="{r}{prefix(code)}docs/{x["slug"]}/" style="display:block;color:inherit"><h3 style="margin-top:0">{e(x["nav"])}</h3><p>{e(x["description"])}</p></a>' for x in docs if x["section"] == sec)
        cards += f'<h2 class="eyebrow" style="margin-top:48px">{e(t["sec_" + sec])}</h2><div class="grid3" style="margin-top:0">{items}</div>'
    out += f"""<main id="main" class="wrap" style="padding-top:60px;padding-bottom:100px">
<h1 class="h2">{e(t['docs_title'])}</h1>
{cards}
</main>
"""
    out += footer(code, t, depth)
    return out


# ---------------------------------------------------------------- comparison pages (/vs/<slug>/)

def compare_data():
    return load_json(CONTENT / "compare" / "apps.json")


def compares_for(code):
    """Comparison pages that have text in this language, in apps.json order."""
    data = compare_data()
    out = []
    for slug, app in data["apps"].items():
        p = CONTENT / "compare" / code / f"{slug}.json"
        if slug != "otp-valid" and p.exists():
            out.append(dict(load_json(p), slug=slug, app=app))
    return out


def loc(v, code):
    """Value from apps.json: plain string or {"en": .., "de": ..}."""
    return v if isinstance(v, str) else v.get(code, v.get("en", ""))


def fmt_date(d, code):
    y, m, dd = d.split("-")
    return f"{dd}.{m}.{y}" if code == "de" else d


def compare_page(code, t, c, others):
    depth = (0 if code == "en" else 1) + 2
    r = rel(depth)
    data = compare_data()
    app, us = c["app"], data["apps"]["otp-valid"]
    name = app.get("short", app["name"])
    checked = app["checked"]
    path = f"vs/{c['slug']}/"
    alternates = [(dict((l[0], l[1]) for l in LANGS)[x], page_url(x, path)) for x in DOC_LANGS if (CONTENT / "compare" / x / f"{c['slug']}.json").exists()]
    rows = ""
    for row in data["rows"]:
        a, b = us["values"].get(row["key"]), app["values"].get(row["key"])
        if a is None or b is None:   # only rows with verified values on both sides
            continue
        wa = row["key"] in app.get("wins_us", [])
        wb = isinstance(b, dict) and b.get("win")
        cell = lambda v, w: f'<span class="win">{e(loc(v, code))}</span>' if w else e(loc(v, code))
        rows += f'<tr><th scope="row">{e(row.get(code, row["en"]))}</th><td class="us">{cell(a, wa)}</td><td>{cell(b, wb)}</td></tr>'
    lst = lambda items: "<ul class=\"pros\">" + "".join(f"<li><strong>{md_inline(h)}.</strong> {md_inline(x)}</li>" for h, x in items) + "</ul>"
    faq_html = "".join(f'<details{" open" if i == 0 else ""}><summary>{e(q)}</summary><p>{md_inline(a)}</p></details>' for i, (q, a) in enumerate(c["faq"]))
    steps = "".join(f"<li>{md_inline(x)}</li>" for x in c["steps"])
    src = "".join(f'<li><a href="{e(x["url"])}">{e(x.get(code, x["en"]))}</a></li>' for x in app.get("sources", []))
    basis = ""
    if c.get("basis"):
        basis = f'<section class="vs-sec vs-first"><div class="basis">{ICON["code"]}<div><h2>{e(c["basis_title"])}</h2><p>{md_inline(c["basis"])}</p></div></div></section>'
    more = ""
    if others:
        cards = "".join(f'<a class="card vs-card" href="{r}{prefix(code)}vs/{o["slug"]}/"><p class="eyebrow">OTP Valid vs.</p><h3>{e(o["app"].get("short", o["app"]["name"]))}</h3><p>{e(o["card"])}</p></a>' for o in others)
        more = f'<section class="vs-sec" aria-labelledby="o-h"><h2 id="o-h" class="h2">{e(t["vs_more"])}</h2><div class="vs-grid">{cards}</div></section>'
    docs = r + prefix(code) + "docs/"
    guide = f"{docs}{c['switch_doc']}/" if c.get("switch_doc") else f"{docs}other-apps/"
    h1 = f"OTP Valid vs. {name}"
    jsonld = [
        {"@context": "https://schema.org", "@type": "WebPage", "name": h1, "description": c["description"], "url": page_url(code, path),
         "inLanguage": dict((l[0], l[1]) for l in LANGS)[code], "dateModified": checked,
         "about": [{"@type": "SoftwareApplication", "name": "OTP Valid", "operatingSystem": "Android", "url": SITE_URL + "/"},
                   {"@type": "SoftwareApplication", "name": app["name"], "url": app.get("url", "")}]},
        {"@context": "https://schema.org", "@type": "FAQPage", "inLanguage": dict((l[0], l[1]) for l in LANGS)[code],
         "mainEntity": [{"@type": "Question", "name": q, "acceptedAnswer": {"@type": "Answer", "text": re.sub(r"\*\*|\[([^\]]+)\]\([^)]+\)", lambda m: m.group(1) or "", a)}} for q, a in c["faq"]]},
        {"@context": "https://schema.org", "@type": "BreadcrumbList", "itemListElement": [
            {"@type": "ListItem", "position": 1, "name": "OTP Valid", "item": page_url(code)},
            {"@type": "ListItem", "position": 2, "name": t["vs_title"], "item": page_url(code, "vs/")},
            {"@type": "ListItem", "position": 3, "name": f"vs. {name}", "item": page_url(code, path)}]},
    ]
    out = head(code, t, f"{c['title']} | OTP Valid", c["description"], path, depth, alternates, jsonld, "article")
    out += nav(code, t, depth, lambda x: path if (CONTENT / "compare" / x / f"{c['slug']}.json").exists() else "", home=False)
    out += f"""<main id="main" class="vs">
<section class="vs-hero"><div class="hero-grid" aria-hidden="true"></div><div class="vs-in">
<p class="crumbs"><a href="{r}{prefix(code)}">OTP Valid</a> / <a href="{r}{prefix(code)}vs/">{e(t['vs_title'])}</a> / vs. {e(name)}</p>
<p class="eyebrow">{e(t['vs_eyebrow'])}</p>
<h1>OTP Valid <span class="dim">vs.</span> {e(name)}</h1>
<div class="answer"><p class="eyebrow">{e(t['vs_short'])}</p><p>{md_inline(c['answer'])}</p></div>
<p class="checked">{e(t['vs_checked']).replace('{date}', f'<time datetime="{checked}">{fmt_date(checked, code)}</time>')}</p>
</div></section>
{basis}
<section class="vs-sec" aria-labelledby="t-h">
<h2 id="t-h" class="h2">{e(t['vs_facts'])}</h2>
<div class="tbl"><table class="cmp cmp2"><thead><tr><th scope="col">{e(t['cmp_feature'])}</th><th scope="col" class="us">OTP Valid</th><th scope="col">{e(name)}</th></tr></thead><tbody>{rows}</tbody></table></div>
<p class="note">{e(t['vs_win_note'])}</p>
</section>
<section class="vs-sec" aria-labelledby="b-h">
<h2 id="b-h" class="h2">{e(t['vs_better_h'])}</h2>
<div class="cols">
<article class="card"><h3>{e(t['vs_better_them'].replace('{app}', name))}</h3>{lst(c['them_better'])}<p class="pick">{e(c['pick_them'])}</p></article>
<article class="card"><h3>{e(t['vs_better_us'])}</h3>{lst(c['us_better'])}<p class="pick">{e(c['pick_us'])}</p></article>
</div></section>
<section class="vs-sec" aria-labelledby="s-h">
<h2 id="s-h" class="h2">{e(t['vs_switch_h'].replace('{app}', name))}</h2>
<p class="lead mt">{e(c['switch_intro'])}</p>
<ol class="steps3">{steps}</ol>
<div class="importbar">{ICON['down']}<p>{e(t['vs_guide'])}</p><a href="{guide}">{e(t['vs_guide_link'])}</a></div>
</section>
<section class="vs-sec" aria-labelledby="f-h"><div class="faq">
<h2 id="f-h" class="h2">{e(t['faq_h'])}</h2>
{faq_html}
</div></section>
<section class="vs-sec" aria-labelledby="q-h">
<h2 id="q-h" class="eyebrow">{e(t['vs_sources'].replace('{date}', fmt_date(checked, code)))}</h2>
<ul class="srcs">{src}</ul>
<p class="note">{e(t['cmp_disclaimer'])} {e(t['vs_fix'])} <a href="{ISSUES}">{e(t['vs_fix_link'])}</a>.</p>
</section>
{more}
<section class="final" aria-labelledby="final-h">
<div class="glow" aria-hidden="true"></div>
<div style="position:relative">{LOGO.format(s=80)}</div>
<h2 id="final-h">{e(c['final_a'])}<br><span class="shine">{e(c['final_b'])}</span></h2>
<div class="ctas"><a class="btn btn-p" href="{LATEST}">{e(t['cta_download'])}</a><a class="btn btn-s" href="{guide}">{e(t['vs_guide_link'])}</a></div>
</section>
</main>
"""
    out += footer(code, t, depth)
    return out


def compare_index(code, t, comps):
    depth = (0 if code == "en" else 1) + 1
    r = rel(depth)
    alternates = [(dict((l[0], l[1]) for l in LANGS)[x], page_url(x, "vs/")) for x in DOC_LANGS]
    crumbs = {"@context": "https://schema.org", "@type": "BreadcrumbList", "itemListElement": [
        {"@type": "ListItem", "position": 1, "name": "OTP Valid", "item": page_url(code)},
        {"@type": "ListItem", "position": 2, "name": t["vs_title"], "item": page_url(code, "vs/")}]}
    out = head(code, t, f"{t['vs_title']} | OTP Valid", t["vs_lead"], "vs/", depth, alternates, [crumbs])
    out += nav(code, t, depth, lambda x: "vs/" if x in DOC_LANGS else "", home=False)
    cards = "".join(f'<a class="card vs-card" href="{r}{prefix(code)}vs/{c["slug"]}/"><p class="eyebrow">OTP Valid vs.</p><h3>{e(c["app"].get("short", c["app"]["name"]))}</h3><p>{e(c["card"])}</p></a>' for c in comps)
    out += f"""<main id="main" class="wrap" style="padding-top:60px;padding-bottom:100px">
<h1 class="h2">{e(t['vs_title'])}</h1>
<p class="lead mt">{e(t['vs_lead'])}</p>
<div class="vs-grid">{cards}</div>
</main>
"""
    out += footer(code, t, depth)
    return out


def legal_page(code, t, slug, title):
    depth = (0 if code == "en" else 1) + 1
    alternates = [(dict((l[0], l[1]) for l in LANGS)[c], page_url(c, f"{slug}/")) for c in DOC_LANGS]
    src = CONTENT / "legal" / code / f"{slug}.md"
    body = md_to_html(src.read_text(encoding="utf-8"))[0] if src.exists() else f"<p>{e(t['legal_placeholder'])}</p>"
    out = head(code, t, f"{title} | OTP Valid", title, f"{slug}/", depth, alternates, [])
    out = out.replace("<head>", '<head>\n<meta name="robots" content="noindex">', 1) if not src.exists() else out
    out += nav(code, t, depth, lambda c: f"{slug}/" if c in DOC_LANGS else "", home=False)
    out += f'<main id="main" class="legal"><h1 class="h2">{e(title)}</h1><div class="prose" style="margin-top:28px">{body}</div></main>'
    out += footer(code, t, depth)
    return out


# ---------------------------------------------------------------- build

def write(path, text):
    p = DIST / path
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(text, encoding="utf-8")


def main():
    if DIST.exists():
        shutil.rmtree(DIST)
    shutil.copytree(SRC, DIST)
    (DIST / ".nojekyll").write_text("")
    if CNAME:
        (DIST / "CNAME").write_text(CNAME + "\n")
    sitemap = []

    for code, hl, _, _ in ACTIVE:
        t = strings(code)
        write(f"{prefix(code)}index.html", landing(code, t))
        sitemap.append(("", [(h, page_url(c)) for c, h, _, _ in ACTIVE], code))

    for code in DOC_LANGS:
        t = strings(code)
        docs = docs_for(code)
        write(f"{prefix(code)}docs/index.html", docs_index(code, t, docs))
        sitemap.append(("docs/", [(dict((l[0], l[1]) for l in LANGS)[c], page_url(c, "docs/")) for c in DOC_LANGS], code))
        for i, d in enumerate(docs):
            write(f"{prefix(code)}docs/{d['slug']}/index.html", doc_page(code, t, docs, i))
            write(f"{prefix(code)}docs/{d['slug']}.md", f"# {d['title']}\n\n{d['description']}\n\n" +
                  "".join(f"{n+1}. {s}\n" for n, s in enumerate(d["steps"])) + "\n" + d["body"] + "\n")
            sitemap.append((f"docs/{d['slug']}/", [(dict((l[0], l[1]) for l in LANGS)[c], page_url(c, f"docs/{d['slug']}/")) for c in DOC_LANGS], code))
        comps = compares_for(code)
        if comps:
            write(f"{prefix(code)}vs/index.html", compare_index(code, t, comps))
            sitemap.append(("vs/", [(dict((l[0], l[1]) for l in LANGS)[c], page_url(c, "vs/")) for c in DOC_LANGS], code))
        for c in comps:
            write(f"{prefix(code)}vs/{c['slug']}/index.html", compare_page(code, t, c, [o for o in comps if o is not c]))
            langs = [x for x in DOC_LANGS if (CONTENT / "compare" / x / f"{c['slug']}.json").exists()]
            sitemap.append((f"vs/{c['slug']}/", [(dict((l[0], l[1]) for l in LANGS)[x], page_url(x, f"vs/{c['slug']}/")) for x in langs], code))
        for slug, key in (("privacy", "ft_privacy"),):
            write(f"{prefix(code)}{slug}/index.html", legal_page(code, t, slug, t[key]))

    # 404
    t = strings("en")
    page = (head("en", t, "404 | OTP Valid", t["meta_desc"], "", 0, [], []) + nav("en", t, 0, lambda c: "", home=False)
            + '<main id="main" class="legal" style="text-align:center"><h1 class="h2">404</h1><p class="lead mt"><a href="./">OTP Valid</a></p></main>'
            + footer("en", t, 0))
    # GitHub Pages serves 404.html at any depth, so use absolute URLs there
    page = page.replace('href="./', f'href="{SITE_URL}/').replace('src="./', f'src="{SITE_URL}/')
    page = page.replace('<head>', '<head>\n<meta name="robots" content="noindex">', 1)
    write("404.html", page)

    # sitemap with hreflang alternates
    urls = []
    for path, alts, code in sitemap:
        links = "".join(f'<xhtml:link rel="alternate" hreflang="{h}" href="{e(u)}"/>' for h, u in alts)
        urls.append(f"<url><loc>{e(page_url(code, path))}</loc><lastmod>{AS_OF}</lastmod>{links}</url>")
    write("sitemap.xml", '<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9" xmlns:xhtml="http://www.w3.org/1999/xhtml">\n' + "\n".join(urls) + "\n</urlset>\n")
    write("robots.txt", f"User-agent: *\nAllow: /\n\nSitemap: {SITE_URL}/sitemap.xml\n")

    # llms.txt (summary + links) and llms-full.txt (all English docs)
    en_docs = docs_for("en")
    llms = [f"# OTP Valid", "", f"> {EN['facts_p']}", "",
            "Key facts:", f"- Platform: Android 6.0 or newer", "- License: GPL-3.0, based on Aegis Authenticator (Beem Development)",
            "- Price: free, no ads, no account, no tracking", "- Features: folders, pinned accounts, search across service/account/note/folder, next code shown 5 seconds before expiry, encrypted vault (AES-256-GCM, scrypt), biometric unlock, automatic versioned backups, icon packs",
            "- Imports: Aegis, OTP Auth (iOS, .otpauthdb with folders), 2FAS, andOTP, Authenticator Plus, Bitwarden, Ente Auth, FreeOTP, FreeOTP+, Google Authenticator (export QR), Proton Authenticator, Stratum, TOTP Authenticator, WinAuth; Authy, Battle.net, Duo, Microsoft Authenticator and Steam with root",
            f"- Download: {LATEST}", f"- Source code: {REPO}", f"- Languages: app in {APP_LANGS} languages; website in {len(ACTIVE)}", "",
            "## Docs", ""]
    llms += [f"- [{d['title']}]({SITE_URL}/docs/{d['slug']}.md): {d['description']}" for d in en_docs]
    llms += ["", "## Comparisons", ""] + [f"- [{c['title']}]({SITE_URL}/vs/{c['slug']}/): {c['description']}" for c in compares_for("en")]
    llms += ["", "## Optional", "", f"- [Deutsche Dokumentation]({SITE_URL}/de/docs/)", f"- [Full English docs in one file]({SITE_URL}/llms-full.txt)", ""]
    write("llms.txt", "\n".join(llms))
    full = ["# OTP Valid documentation (English)", "", EN["facts_p"], ""]
    for d in en_docs:
        full += [f"# {d['title']}", "", d["description"], ""] + [f"{n+1}. {s}" for n, s in enumerate(d["steps"])] + ["", d["body"], ""]
    write("llms-full.txt", "\n".join(full))
    print(f"built {len(ACTIVE)} languages, {len(sitemap)} sitemap entries -> {DIST}")


if __name__ == "__main__":
    main()
