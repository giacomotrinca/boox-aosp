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

// The command that apps run. It has no privileges: it hands its terminal to booxsud, which asks
// the user and runs the command.

#include <errno.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <unistd.h>

#include <string>
#include <vector>

#include <android-base/unique_fd.h>

#include "protocol.h"

static int gSocket = -1;

static void forwardSignal(int signal) {
    const int saved = errno;
    const char byte = static_cast<char>(signal);
    send(gSocket, &byte, 1, MSG_NOSIGNAL | MSG_DONTWAIT);
    errno = saved;
}

int main(int argc, char** argv) {
    std::string user = "0";
    std::string shell = "/system/bin/sh";
    std::vector<std::string> command;
    int i = 1;
    bool line = false;
    // su [options] [user] [command...], where -c takes a line for the shell.
    for (; i < argc && argv[i][0] == '-'; i++) {
        const std::string option = argv[i];
        if (option == "-c" || option == "--command") {
            if (++i == argc) return 2;
            command = {shell, "-c", argv[i]};
            line = true;
        } else if (option == "-s" || option == "--shell") {
            if (++i == argc) return 2;
            shell = argv[i];
            if (line) command[0] = shell;
        } else if (option == "-v" || option == "--version") {
            puts("1:BOOXSU");
            return 0;
        } else if (option == "-V") {
            puts("1");
            return 0;
        } else if (option != "-" && option != "-l" && option != "--login" && option != "-mm" &&
                   option != "-M" && option != "--mount-master") {
            fprintf(stderr, "usage: su [-c LINE] [USER [COMMAND...]]\n");
            return option == "-h" || option == "--help" ? 0 : 2;
        }
    }
    if (i < argc) user = argv[i++];
    if (i + 1 < argc && std::string(argv[i]) == "-c" && !line) {
        command = {shell, "-c", argv[i + 1]};
        i += 2;
    }
    while (i < argc) command.push_back(argv[i++]);
    if (command.empty() && shell != "/system/bin/sh") command = {shell};

    const char* term = getenv("TERM");
    char cwd[4096];
    if (getcwd(cwd, sizeof(cwd)) == nullptr) strcpy(cwd, "/");
    std::string message = "R";
    for (const std::string& s : {std::string(term ? term : ""), std::string(cwd), user}) {
        message.append(s.c_str(), s.size() + 1);
    }
    if (command.empty()) message.push_back('\0');
    for (const std::string& s : command) message.append(s.c_str(), s.size() + 1);
    if (message.size() > kMaxMessage) {
        fprintf(stderr, "su: command too long\n");
        return 126;
    }

    android::base::unique_fd socket(::socket(AF_UNIX, SOCK_SEQPACKET | SOCK_CLOEXEC, 0));
    sockaddr_un address;
    const socklen_t length = suAddress(&address);
    if (socket == -1 || connect(socket, reinterpret_cast<sockaddr*>(&address), length) != 0) {
        fprintf(stderr, "su: service not running\n");
        return 1;
    }
    gSocket = socket;

    int fds[3] = {0, 1, 2};
    iovec data = {message.data(), message.size()};
    alignas(cmsghdr) char control[CMSG_SPACE(sizeof(fds))] = {};
    msghdr header = {};
    header.msg_iov = &data;
    header.msg_iovlen = 1;
    header.msg_control = control;
    header.msg_controllen = sizeof(control);
    cmsghdr* rights = CMSG_FIRSTHDR(&header);
    rights->cmsg_level = SOL_SOCKET;
    rights->cmsg_type = SCM_RIGHTS;
    rights->cmsg_len = CMSG_LEN(sizeof(fds));
    memcpy(CMSG_DATA(rights), fds, sizeof(fds));
    for (int signal : {SIGINT, SIGTERM, SIGHUP, SIGQUIT, SIGWINCH}) {
        struct sigaction action = {};
        action.sa_handler = forwardSignal;
        action.sa_flags = SA_RESTART;
        sigaction(signal, &action, nullptr);
    }
    if (TEMP_FAILURE_RETRY(sendmsg(socket, &header, MSG_NOSIGNAL)) == -1) {
        perror("su");
        return 1;
    }
    unsigned char status;
    if (TEMP_FAILURE_RETRY(recv(socket, &status, 1, 0)) != 1) {
        fprintf(stderr, "su: permission denied\n");
        return 1;
    }
    return status;
}
