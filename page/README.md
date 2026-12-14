# OTP Valid website

Static website with docs for OTP Valid, built for GitHub Pages. No framework,
no npm, no CI: one Python script (standard library only) turns `content/` and
`src/` into plain HTML in `dist/`.

## Build

```sh
cd page
python3 build.py                 # writes dist/
python3 -m http.server -d dist 8000   # preview at http://localhost:8000
```

Settings via environment variables:

| Variable   | Default                                  | Purpose                                        |
|------------|------------------------------------------|------------------------------------------------|
| `SITE_URL` | `https://otp-valid.com`                  | Absolute URL used for canonical, hreflang, sitemap, OG |
| `CNAME`    | `otp-valid.com`                          | Custom domain, writes `dist/CNAME` (set empty to skip) |

The site runs at https://otp-valid.com (GitHub Pages, custom domain, HTTPS via Cloudflare). For a GitHub Pages preview without the domain: `SITE_URL=https://zenfokus.github.io/otp-valid CNAME= python3 build.py`.

## Layout

```
content/i18n/<lang>.json   UI strings per language (en is the fallback for missing keys)
content/docs/<lang>/*.md   Docs (en and de). Front matter: title, nav, section, order,
                           description, summary (steps separated by |), image
content/compare/apps.json  Facts for the comparison pages /vs/<slug>/ (one entry per app, sources,
                           check date). A row only shows when both apps have a value.
content/compare/<lang>/<slug>.json  Text of one comparison page (en, de). The page is built
                           when this file exists; apps without it stay unlisted.
content/legal/<lang>/*.md  privacy.md per language. Without it the page
                           shows a placeholder and is set to noindex. No imprint page (private, non-commercial site).
src/css, src/js, src/img, src/fonts   Copied to dist/ as they are
build.py                   Generator
```

English lives at the root (`/`, also `x-default`), every other language under
`/<code>/`. Docs exist in English and German; other languages link to the English docs.
Languages other than en/de were translated with AI help and carry a short note
(`machine_note`). To add a language, copy `content/i18n/en.json` to
`content/i18n/<code>.json` (code from the `LANGS` list in `build.py`) and translate it.

## SEO and GEO

Every page gets canonical, hreflang (+ x-default), Open Graph and JSON-LD
(SoftwareApplication, FAQPage, TechArticle, HowTo, BreadcrumbList). The build also writes
`sitemap.xml` with language alternates, `robots.txt`, `llms.txt`, `llms-full.txt` and a
Markdown copy of every doc page next to its HTML (`/docs/<slug>.md`).

## Deploy to GitHub Pages (without Actions)

The repository keeps the sources; the built site goes to a separate `gh-pages` branch.
GitHub then serves it via "Deploy from a branch" (Settings › Pages › Source: `gh-pages`, `/`).

```sh
cd page && python3 build.py
cd dist
git init -q && git checkout -q -b gh-pages
git add -A && git commit -qm "Website build"
git push -f https://github.com/zenfokus/otp-valid.git gh-pages
```

Note: GitHub runs its own small "pages build and deployment" job on every push to the
Pages branch, so bundle website updates. Pages on a private repository needs a paid plan;
on a public repository it is free.

## Content rules

- Screenshots and demo data are invented. Never use real accounts.
- Third-party logos appear only inside app screenshots; the footer carries the trademark note.
- Comparison values need a source (`SOURCES` in `build.py`). Unknown values stay "n/a".
- Fonts: Inter and JetBrains Mono, self-hosted (SIL OFL 1.1, licenses in `src/fonts/`).
