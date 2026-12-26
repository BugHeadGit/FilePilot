<p align="center"><img src="assets/logo.png" width="160" alt="File Pilot logo"></p>

# File Pilot

File Pilot is a Windows app for seeing, managing and cleaning the files on your PC, made for beginners. It looks and works like File Explorer and helps you free up space on drive C.

## Download

- [FilePilot-Setup.exe](https://github.com/BugHeadGit/FilePilot/releases/latest/download/FilePilot-Setup.exe) (installer)
- [FilePilot-Portable.zip](https://github.com/BugHeadGit/FilePilot/releases/latest/download/FilePilot-Portable.zip) (no installation)

The files are built by GitHub Actions. The links work after the first successful build. The app is not code signed, so Windows SmartScreen may show a warning.

## Features

- Drive overview with used and free space
- Browse all files, including hidden files and the Recycle Bin
- Scan: a virtual list of junk and large files (200 MB or more). Nothing is copied or saved to your disk
- Red circle on junk: temporary files, crash dumps, browser cache, update downloads, Recycle Bin contents
- Open, rename, move and permanently delete
- System folders are protected

Deleted files cannot be recovered. Large files without a red circle are not junk; check them before deleting. Some system temporary files need "Run as administrator".

## Built with

C++23 (file engine), Java 27 with FlatLaf (interface), GitHub Actions (build).

## Developer

Muhammad Al Farid Saputra
