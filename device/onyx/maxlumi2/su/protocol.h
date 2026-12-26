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

#pragma once

#include <stddef.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/un.h>

// One connection per request, on an abstract socket. The first message starts with a letter:
//   R  run a command as root. Carries stdin, stdout and stderr, then zero-terminated strings:
//      terminal type, working directory, user, command ("" for a shell) and its arguments.
//      Afterwards the client sends signal numbers, one byte each, and receives the exit status
//      as one byte.
// Only for the home app, which shows the question:
//   A  "A<request> <1 allow, 0 deny>"
//   L  returns the saved choices, one "<uid> <1|0> <package>" per line
//   F  "F<package>" forgets a choice
constexpr size_t kMaxMessage = 128 * 1024;

inline socklen_t suAddress(sockaddr_un* address) {
    static constexpr char kName[] = "boox.su";
    memset(address, 0, sizeof(*address));
    address->sun_family = AF_UNIX;
    memcpy(address->sun_path + 1, kName, sizeof(kName) - 1);
    return offsetof(sockaddr_un, sun_path) + sizeof(kName);
}
