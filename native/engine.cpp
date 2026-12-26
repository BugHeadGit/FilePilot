#include <windows.h>
#include <algorithm>
#include <cwctype>
#include <iostream>
#include <string>
#include <vector>
using std::wstring;

static wstring lower(wstring s) { for (auto& c : s) c = static_cast<wchar_t>(std::towlower(c)); return s; }
static wstring longPath(const wstring& p) { return L"\\\\?\\" + p; }
static std::string utf8(const wstring& w) {
    int n = WideCharToMultiByte(CP_UTF8, 0, w.data(), (int)w.size(), nullptr, 0, nullptr, nullptr);
    std::string s(n, 0);
    WideCharToMultiByte(CP_UTF8, 0, w.data(), (int)w.size(), s.data(), n, nullptr, nullptr);
    return s;
}
static wstring wide(const std::string& s) {
    int n = MultiByteToWideChar(CP_UTF8, 0, s.data(), (int)s.size(), nullptr, 0);
    wstring w(n, 0);
    MultiByteToWideChar(CP_UTF8, 0, s.data(), (int)s.size(), w.data(), n);
    return w;
}
static wstring normalize(const wstring& p) {
    wchar_t buf[32768];
    DWORD n = GetFullPathNameW(p.c_str(), 32768, buf, nullptr);
    wstring r = (n > 0 && n < 32768) ? wstring(buf, n) : p;
    while (r.size() > 3 && r.back() == L'\\') r.pop_back();
    return r;
}
// System locations that must never be deleted, renamed or moved.
static bool isProtected(const wstring& path) {
    wstring p = lower(normalize(path));
    if (p.size() <= 3 || p[1] != L':') return true;
    wstring r = p.substr(3);
    auto within = [&](const wstring& d) { return r == d || r.starts_with(d + L"\\"); };
    if (r.starts_with(L"windows\\temp\\") || r.starts_with(L"windows\\softwaredistribution\\download\\")) return false;
    for (auto d : {L"windows", L"program files", L"program files (x86)", L"programdata",
                   L"system volume information", L"boot", L"recovery", L"efi"})
        if (within(d)) return true;
    for (auto f : {L"users", L"$recycle.bin", L"pagefile.sys", L"hiberfil.sys", L"swapfile.sys", L"bootmgr"})
        if (r == f) return true;
    if (r.starts_with(L"users\\")) {
        size_t s = r.find(L'\\', 6);
        if (s == wstring::npos) return true;
        wstring rest = r.substr(s + 1);
        for (auto f : {L"desktop", L"documents", L"downloads", L"pictures", L"music", L"videos", L"appdata",
                       L"appdata\\local", L"appdata\\roaming", L"appdata\\locallow", L"appdata\\local\\temp"})
            if (rest == f) return true;
    }
    return false;
}
template <class F> static void forEach(const wstring& dir, F fn) {
    WIN32_FIND_DATAW d;
    wstring base = dir.back() == L'\\' ? dir : dir + L"\\";
    HANDLE h = FindFirstFileW(longPath(base + L"*").c_str(), &d);
    if (h == INVALID_HANDLE_VALUE) return;
    do {
        wstring n = d.cFileName;
        if (n != L"." && n != L"..") fn(base + n, d);
    } while (FindNextFileW(h, &d));
    FindClose(h);
}
static bool isDir(const WIN32_FIND_DATAW& d) { return d.dwFileAttributes & FILE_ATTRIBUTE_DIRECTORY; }
static bool isLink(const WIN32_FIND_DATAW& d) { return d.dwFileAttributes & FILE_ATTRIBUTE_REPARSE_POINT; }
static unsigned long long sizeOf(const WIN32_FIND_DATAW& d) {
    return (static_cast<unsigned long long>(d.nFileSizeHigh) << 32) | d.nFileSizeLow;
}
static unsigned long long treeSize(const wstring& dir) {
    unsigned long long total = 0;
    forEach(dir, [&](const wstring& p, const WIN32_FIND_DATAW& d) {
        if (isLink(d)) return;
        total += isDir(d) ? treeSize(p) : sizeOf(d);
    });
    return total;
}
static void emit(char flag, unsigned long long size, const wstring& p) {
    std::cout << flag << '\t' << size << '\t' << utf8(p) << std::endl;
}
static std::vector<wstring> junkDirs(const wstring& root) {
    std::vector<wstring> v{root + L"Windows\\Temp", root + L"Windows\\SoftwareDistribution\\Download"};
    forEach(root + L"$Recycle.Bin", [&](const wstring& p, const WIN32_FIND_DATAW& d) { if (isDir(d)) v.push_back(p); });
    forEach(root + L"Users", [&](const wstring& u, const WIN32_FIND_DATAW& d) {
        if (!isDir(d) || isLink(d)) return;
        for (auto s : {L"Temp", L"CrashDumps", L"Google\\Chrome\\User Data\\Default\\Cache",
                       L"Microsoft\\Edge\\User Data\\Default\\Cache"})
            v.push_back(u + L"\\AppData\\Local\\" + s);
    });
    return v;
}
static void walk(const wstring& dir, const std::vector<wstring>& skip) {
    forEach(dir, [&](const wstring& p, const WIN32_FIND_DATAW& d) {
        if (isLink(d)) return;
        wstring l = lower(p);
        if (isDir(d)) {
            if (std::find(skip.begin(), skip.end(), l) == skip.end()) walk(p, skip);
        } else if (!isProtected(p)) {
            if (l.ends_with(L".tmp") || l.ends_with(L".dmp") || l.ends_with(L".chk")) emit('J', sizeOf(d), p);
            else if (sizeOf(d) >= 200ull * 1024 * 1024) emit('L', sizeOf(d), p);
        }
    });
}
static void scan(const wstring& root) {
    auto dirs = junkDirs(root);
    for (const auto& dir : dirs)
        forEach(dir, [&](const wstring& p, const WIN32_FIND_DATAW& d) {
            if (lower(p).ends_with(L"\\desktop.ini") || isProtected(p)) return;
            emit('J', isLink(d) ? 0 : isDir(d) ? treeSize(p) : sizeOf(d), p);
        });
    for (auto& s : dirs) s = lower(s);
    walk(root, dirs);
}
static bool removeTree(const wstring& p) {
    wstring lp = longPath(p);
    DWORD a = GetFileAttributesW(lp.c_str());
    if (a == INVALID_FILE_ATTRIBUTES) return false;
    bool dir = a & FILE_ATTRIBUTE_DIRECTORY;
    if (dir && !(a & FILE_ATTRIBUTE_REPARSE_POINT))
        forEach(p, [&](const wstring& c, const WIN32_FIND_DATAW&) { removeTree(c); });
    if (a & FILE_ATTRIBUTE_READONLY) SetFileAttributesW(lp.c_str(), a & ~FILE_ATTRIBUTE_READONLY);
    return dir ? RemoveDirectoryW(lp.c_str()) : DeleteFileW(lp.c_str());
}
int wmain(int argc, wchar_t** argv) {
    wstring cmd = argc > 1 ? argv[1] : L"";
    if (cmd == L"scan" && argc > 2) {
        wstring root = argv[2];
        if (root.back() != L'\\') root += L'\\';
        scan(root);
    } else if (cmd == L"check" && argc > 2) {
        return isProtected(argv[2]) ? 1 : 0;
    } else if (cmd == L"delete") {
        std::string line;
        while (std::getline(std::cin, line)) {
            if (!line.empty() && line.back() == '\r') line.pop_back();
            if (line.empty()) continue;
            wstring p = normalize(wide(line));
            bool ok = !isProtected(p) && removeTree(p);
            std::cout << (ok ? "OK\t" : "FAIL\t") << line << std::endl;
        }
    } else return 2;
    return 0;
}
