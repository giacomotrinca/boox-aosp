/*
 * Copyright (C) 2026 The Boox AOSP project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

// Runs commands as root for the apps that the user allowed. An unknown app is refused unless
// somebody says yes on the screen within half a minute; the answer is remembered by package.

#define LOG_TAG "booxsud"

#include <errno.h>
#include <fcntl.h>
#include <grp.h>
#include <pwd.h>
#include <signal.h>
#include <stdlib.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/time.h>
#include <sys/wait.h>
#include <unistd.h>

#include <algorithm>
#include <chrono>
#include <condition_variable>
#include <map>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#include <android-base/file.h>
#include <android-base/logging.h>
#include <android-base/parseint.h>
#include <android-base/strings.h>
#include <android-base/unique_fd.h>

#include "protocol.h"

using android::base::unique_fd;

namespace {

constexpr char kHome[] = "org.booxaosp.home";
constexpr char kChoices[] = "/data/misc/booxsu";
constexpr uid_t kShell = 2000, kFirstApp = 10000, kLastApp = 19999;
constexpr auto kAnswerTime = std::chrono::seconds(30);

struct Choice {
    uid_t uid;
    bool allowed;
};

std::mutex gChoicesLock; // the file
std::mutex gAskLock;     // one question at a time
std::mutex gAnswerLock;  // the next three
std::condition_variable gAnswered;
int gRequest = 0;
int gAnswer = -1;

/** Owner of a package, from its data folder: -1 if it is not installed any more. */
uid_t ownerOf(const std::string& package) {
    struct stat info;
    if (package.empty() || package.find('/') != std::string::npos || package[0] == '.' ||
        stat(("/data/user/0/" + package).c_str(), &info) != 0) {
        return static_cast<uid_t>(-1);
    }
    return info.st_uid;
}

std::map<std::string, Choice> readChoicesLocked() {
    std::map<std::string, Choice> choices;
    std::string content;
    android::base::ReadFileToString(kChoices, &content);
    for (const std::string& line : android::base::Split(content, "\n")) {
        const auto words = android::base::Split(line, " ");
        uid_t uid;
        if (words.size() != 3 || !android::base::ParseUint(words[0], &uid)) continue;
        // Uids are given to other apps after an uninstall: both must still match.
        if (ownerOf(words[2]) == uid) choices[words[2]] = {uid, words[1] == "1"};
    }
    return choices;
}

std::string format(const std::map<std::string, Choice>& choices) {
    std::string out;
    for (const auto& [package, choice] : choices) {
        out += std::to_string(choice.uid) + (choice.allowed ? " 1 " : " 0 ") + package + "\n";
    }
    return out;
}

void writeChoicesLocked(const std::map<std::string, Choice>& choices) {
    const std::string next = std::string(kChoices) + ".new";
    if (!android::base::WriteStringToFile(format(choices), next, 0600, 0, 0) ||
        rename(next.c_str(), kChoices) != 0) {
        PLOG(ERROR) << "cannot save the choices";
    }
}

/** Runs a system command and returns what it printed. */
std::string run(const std::vector<std::string>& command) {
    int ends[2];
    if (pipe2(ends, O_CLOEXEC) != 0) return "";
    unique_fd in(ends[0]), out(ends[1]);
    std::vector<char*> argv;
    for (const std::string& s : command) argv.push_back(const_cast<char*>(s.c_str()));
    argv.push_back(nullptr);
    const pid_t pid = fork();
    if (pid == 0) {
        dup2(out, 1);
        execv(argv[0], argv.data());
        _exit(127);
    }
    out.reset();
    std::string text;
    android::base::ReadFdToString(in, &text);
    if (pid > 0) TEMP_FAILURE_RETRY(waitpid(pid, nullptr, 0));
    return text;
}

/**
 * Who asks and gets no answer must wait before asking again, each time twice as long: the question covers what one is
 * doing, and an app must not win by asking for ever. In memory only: a restart forgets it.
 */
struct Patience {
    int times = 0;
    std::chrono::steady_clock::time_point until;
};
std::map<uid_t, Patience> gPatience; // under gAskLock

/** How many are being served, for each uid: each one costs a thread. */
class Seat {
  public:
    explicit Seat(uid_t uid) : uid_(uid) {
        std::lock_guard<std::mutex> lock(lock_);
        taken_ = seats_[uid] < kMaxSeats;
        if (taken_) seats_[uid]++;
    }
    ~Seat() {
        std::lock_guard<std::mutex> lock(lock_);
        if (taken_ && --seats_[uid_] == 0) seats_.erase(uid_);
    }
    bool taken() const { return taken_; }

  private:
    static constexpr int kMaxSeats = 32;
    static inline std::mutex lock_;
    static inline std::map<uid_t, int> seats_;
    const uid_t uid_;
    bool taken_;
};

void setReceiveTimeout(int socket, time_t seconds) {
    const timeval time = {.tv_sec = seconds, .tv_usec = 0};
    setsockopt(socket, SOL_SOCKET, SO_RCVTIMEO, &time, sizeof(time));
}

std::string packageOf(uid_t uid) {
    // package:org.example.app uid:10123
    for (const std::string& line : android::base::Split(
                 run({"/system/bin/cmd", "package", "list", "packages", "--uid",
                      std::to_string(uid)}), "\n")) {
        const auto words = android::base::Split(line, " ");
        if (words.size() < 2 || !android::base::StartsWith(words[0], "package:")) continue;
        const std::string package = words[0].substr(8);
        if (ownerOf(package) == uid) return package;
    }
    return "";
}

bool isAllowed(uid_t uid) {
    if (uid == 0 || uid == kShell) return true; // adb is authorized by its key
    if (uid < kFirstApp || uid > kLastApp) return false;

    auto saved = [uid]() -> int {
        std::lock_guard<std::mutex> lock(gChoicesLock);
        for (const auto& [package, choice] : readChoicesLocked()) {
            if (choice.uid == uid) return choice.allowed;
        }
        return -1;
    };
    if (const int choice = saved(); choice >= 0) return choice;

    std::lock_guard<std::mutex> ask(gAskLock);
    if (const int choice = saved(); choice >= 0) return choice; // answered while we waited
    Patience& patience = gPatience[uid];
    if (std::chrono::steady_clock::now() < patience.until) return false;
    const std::string package = packageOf(uid);
    if (package.empty()) return false;

    int request;
    {
        std::lock_guard<std::mutex> lock(gAnswerLock);
        request = ++gRequest;
        gAnswer = -1;
    }
    run({"/system/bin/cmd", "activity", "start-activity", "--user", "0", "-n",
         std::string(kHome) + "/.RootActivity", "--ei", "request", std::to_string(request), "--es",
         "package", package});
    int answer;
    {
        std::unique_lock<std::mutex> lock(gAnswerLock);
        gAnswered.wait_for(lock, kAnswerTime, [] { return gAnswer >= 0; });
        answer = gAnswer;
        gRequest++; // later answers are not for this question
    }
    LOG(INFO) << package << " asked for root: "
              << (answer < 0 ? "no answer" : answer ? "allowed" : "denied");
    if (answer < 0) {
        patience.until = std::chrono::steady_clock::now() +
                         std::chrono::seconds(30 << std::min(patience.times++, 7));
        return false;
    }
    gPatience.erase(uid);
    std::lock_guard<std::mutex> lock(gChoicesLock);
    auto choices = readChoicesLocked();
    choices[package] = {uid, answer == 1};
    writeChoicesLocked(choices);
    return answer == 1;
}

void execute(int socket, const std::vector<std::string>& words, unique_fd fds[3]) {
    // terminal, folder, user, command...
    uid_t uid = 0;
    gid_t gid = 0;
    if (!android::base::ParseUint(words[2], &uid)) {
        const passwd* entry = getpwnam(words[2].c_str());
        if (entry == nullptr) {
            dprintf(fds[2], "su: unknown user %s\n", words[2].c_str());
            const unsigned char status = 1;
            send(socket, &status, 1, MSG_NOSIGNAL);
            return;
        }
        uid = entry->pw_uid;
    }
    gid = uid;

    // Everything is ready before fork(): other threads may be holding the locks of malloc.
    std::vector<std::string> command(words.begin() + 3, words.end());
    if (command.size() == 1 && command[0].empty()) command = {"/system/bin/sh"};
    std::vector<char*> argv;
    for (std::string& s : command) argv.push_back(s.data());
    argv.push_back(nullptr);
    std::vector<std::string> variables = {"TERM=" + words[0], "HOME=/", "SHELL=/system/bin/sh"};
    for (char** e = environ; *e != nullptr; e++) variables.emplace_back(*e);
    std::vector<char*> environment;
    for (std::string& s : variables) environment.push_back(s.data());
    environment.push_back(nullptr);

    const pid_t pid = fork();
    if (pid == 0) {
        setsid();
        for (int i = 0; i < 3; i++) dup2(fds[i], i);
        if (chdir(words[1].c_str()) != 0 && chdir("/") != 0) _exit(126);
        if (setgroups(0, nullptr) != 0 || setresgid(gid, gid, gid) != 0 ||
            setresuid(uid, uid, uid) != 0) {
            _exit(126);
        }
        for (int number : {SIGHUP, SIGINT, SIGQUIT, SIGPIPE, SIGTERM}) signal(number, SIG_DFL);
        environ = environment.data();
        execvp(argv[0], argv.data());
        dprintf(2, "su: %s: %s\n", argv[0], strerror(errno));
        _exit(127);
    }
    for (int i = 0; i < 3; i++) fds[i].reset();
    if (pid < 0) return;

    std::mutex lock;
    bool ended = false; // after that the pid may belong to somebody else
    std::thread waiter([&] {
        siginfo_t info;
        TEMP_FAILURE_RETRY(waitid(P_PID, pid, &info, WEXITED | WNOWAIT));
        std::lock_guard<std::mutex> guard(lock);
        ended = true;
        int status = 0;
        TEMP_FAILURE_RETRY(waitpid(pid, &status, 0));
        const unsigned char code =
                WIFEXITED(status) ? WEXITSTATUS(status) : 128 + WTERMSIG(status);
        send(socket, &code, 1, MSG_NOSIGNAL);
        shutdown(socket, SHUT_RDWR);
    });
    auto forward = [&](int number) {
        std::lock_guard<std::mutex> guard(lock);
        if (!ended) kill(-pid, number);
    };
    char number;
    while (TEMP_FAILURE_RETRY(recv(socket, &number, 1, 0)) == 1) forward(number);
    forward(SIGHUP); // the client is gone
    waiter.join();
}

void serve(unique_fd socket) {
    ucred peer;
    socklen_t length = sizeof(peer);
    if (getsockopt(socket, SOL_SOCKET, SO_PEERCRED, &peer, &length) != 0) return;
    const Seat seat(peer.uid);
    if (!seat.taken()) return;
    setReceiveTimeout(socket, 5); // who connects and says nothing does not keep the thread

    std::vector<char> buffer(kMaxMessage);
    iovec data = {buffer.data(), buffer.size()};
    alignas(cmsghdr) char control[CMSG_SPACE(3 * sizeof(int))] = {};
    msghdr header = {};
    header.msg_iov = &data;
    header.msg_iovlen = 1;
    header.msg_control = control;
    header.msg_controllen = sizeof(control);
    const ssize_t size = TEMP_FAILURE_RETRY(recvmsg(socket, &header, MSG_CMSG_CLOEXEC));
    unique_fd fds[3];
    for (cmsghdr* c = CMSG_FIRSTHDR(&header); c != nullptr; c = CMSG_NXTHDR(&header, c)) {
        if (c->cmsg_level != SOL_SOCKET || c->cmsg_type != SCM_RIGHTS) continue;
        const size_t count = (c->cmsg_len - CMSG_LEN(0)) / sizeof(int);
        for (size_t i = 0; i < count; i++) {
            int fd;
            memcpy(&fd, CMSG_DATA(c) + i * sizeof(int), sizeof(fd));
            if (i < 3) fds[i].reset(fd);
            else close(fd);
        }
    }
    setReceiveTimeout(socket, 0); // from here on signals come when they come
    if (size < 1 || (header.msg_flags & (MSG_TRUNC | MSG_CTRUNC)) != 0) return;
    const std::string body(buffer.data() + 1, size - 1);

    if (buffer[0] == 'R') {
        if (body.empty() || body.back() != '\0' || fds[2] == -1) return;
        const auto words = android::base::Split(body.substr(0, body.size() - 1),
                                                std::string(1, '\0'));
        if (words.size() >= 4 && isAllowed(peer.uid)) execute(socket, words, fds);
        return;
    }

    if (peer.uid != 0 && peer.uid != ownerOf(kHome)) return;
    if (buffer[0] == 'A') {
        int request, answer;
        if (sscanf(body.c_str(), "%d %d", &request, &answer) != 2) return;
        std::lock_guard<std::mutex> lock(gAnswerLock);
        if (request != gRequest || gAnswer >= 0) return;
        gAnswer = answer == 1;
        gAnswered.notify_all();
    } else if (buffer[0] == 'L') {
        std::lock_guard<std::mutex> lock(gChoicesLock);
        const std::string text = format(readChoicesLocked());
        send(socket, text.data(), text.size(), MSG_NOSIGNAL);
    } else if (buffer[0] == 'F') {
        std::lock_guard<std::mutex> lock(gChoicesLock);
        auto choices = readChoicesLocked();
        if (choices.erase(body) != 0) writeChoicesLocked(choices);
    }
}

} // namespace

int main(int, char** argv) {
    android::base::InitLogging(argv, android::base::LogdLogger());
    signal(SIGPIPE, SIG_IGN);
    umask(022);
    unique_fd listener(socket(AF_UNIX, SOCK_SEQPACKET | SOCK_CLOEXEC, 0));
    sockaddr_un address;
    const socklen_t length = suAddress(&address);
    if (listener == -1 || bind(listener, reinterpret_cast<sockaddr*>(&address), length) != 0 ||
        listen(listener, 8) != 0) {
        PLOG(FATAL) << "cannot listen";
    }
    while (true) {
        unique_fd client(TEMP_FAILURE_RETRY(accept4(listener, nullptr, nullptr, SOCK_CLOEXEC)));
        if (client == -1) {
            PLOG(ERROR) << "accept";
            sleep(1);
            continue;
        }
        std::thread([](unique_fd c) { serve(std::move(c)); }, std::move(client)).detach();
    }
}
