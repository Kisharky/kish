# Kish

An Android phone app (`android/app`), a Wear OS app (`android/watch`) and a small Windows helper (`pc-helper`) around the owner's Hermes Agent.

- Private notes live in STATUS.md, which is in .gitignore. Never put personal details (server addresses, accounts, names, devices) in committed files.
- The owner's terminal is Windows PowerShell 5.1: give PowerShell commands, never `&&`.
- Everything is built and tested by `.github/workflows/kish.yml`. A push to `main` that passes becomes an update on the owner's phone and watch, so `android/WHATS-NEW.md` has to say what changed, in plain words.
- Keep features free by default and keep Kannada, English and Hindi working in every new feature. Don't call anything a "demo".
- Commits and pull requests are credited to the owner only: no `Co-Authored-By`, session link or "Generated with" line.
