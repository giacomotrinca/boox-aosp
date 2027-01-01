/* The same static program on two kernels: what the kernel costs, not what the chip can do.
 * No libc of the system, no files written. Plain text on stdout:
 *   I key value                                   conditions
 *   R test cpu unit median p10 p90 max samples    results; "n/a" when the kernel says no */
#include <sched.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <fcntl.h>
#include <time.h>
#include <unistd.h>
#include <sys/mman.h>
#include <sys/mount.h>
#include <sys/prctl.h>
#include <sys/reboot.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/wait.h>
#include <linux/reboot.h>

typedef uint64_t u64;
typedef uint32_t u32;

enum { ROUNDS = 31, TICKS = 180, MB = 1 << 20, BUF = 16 * MB, MAXCPU = 64 };
#define BATCH_NS 5000000ull
#define FRAME_NS 11111111ull	/* the panel wants a frame 90 times a second */

static char *src, *dst;
static int ncpu, a[2], b[2], memfd = -1;

static u64 now(void)
{
	struct timespec t;
	clock_gettime(CLOCK_MONOTONIC, &t);
	return (u64)t.tv_sec * 1000000000ull + (u64)t.tv_nsec;
}

static int pin(int cpu)
{
	unsigned long m[MAXCPU / (8 * sizeof(long))] = { 0 };
	m[(u32)cpu / (8 * sizeof(long))] = 1ul << ((u32)cpu % (8 * sizeof(long)));
	return syscall(__NR_sched_setaffinity, 0, sizeof m, m) < 0;
}

static void die_with_parent(void)
{
	prctl(PR_SET_PDEATHSIG, SIGKILL, 0, 0, 0);
}

/* ---- conditions ---- */

/* First line of a file, "n/a" when it is missing: paths move between 4.19 and 7.4. */
static const char *line(const char *path)
{
	static char s[256];
	int fd = open(path, O_RDONLY), n = fd < 0 ? -1 : (int)read(fd, s, sizeof s - 1);
	if (fd >= 0)
		close(fd);
	if (n <= 0)
		return "n/a";
	s[n] = 0;
	for (char *p = s; *p; p++)
		if (*p == '\n')
			*p = 0;
	return *s ? s : "n/a";
}

static void conditions(const char *when)
{
	static const char *const vuln[] = { "meltdown", "spectre_v2", "spec_store_bypass" };
	static const char *const freq[] = { "scaling_governor", "scaling_cur_freq", "scaling_min_freq", "scaling_max_freq" };
	char p[128], hot[64] = "n/a";
	long top = -1;

	for (int c = 0; c < ncpu; c += 4)
		for (int i = 0; i < 4; i++) {
			snprintf(p, sizeof p, "/sys/devices/system/cpu/cpu%d/cpufreq/%s", c, freq[i]);
			printf("I %s.cpu%d.%s %s\n", when, c, freq[i], line(p));
		}
	for (int z = 0; z < 64; z++) {
		snprintf(p, sizeof p, "/sys/class/thermal/thermal_zone%d/type", z);
		const char *t = line(p);
		if (strncmp(t, "cpu", 3))
			continue;
		char name[48];
		snprintf(name, sizeof name, "%s", t);
		snprintf(p, sizeof p, "/sys/class/thermal/thermal_zone%d/temp", z);
		long v = atol(line(p));
		if (v > top) {
			top = v;
			snprintf(hot, sizeof hot, "%ld (%s)", v, name);
		}
	}
	printf("I %s.hottest_cpu_zone %s\n", when, hot);
	printf("I %s.loadavg %s\n", when, line("/proc/loadavg"));
	if (strcmp(when, "before"))
		return;
	printf("I kernel %s\n", line("/proc/version"));
	printf("I uptime %s\n", line("/proc/uptime"));
	printf("I online %s\n", line("/sys/devices/system/cpu/online"));
	for (int i = 0; i < 3; i++) {
		snprintf(p, sizeof p, "/sys/devices/system/cpu/vulnerabilities/%s", vuln[i]);
		printf("I %s %s\n", vuln[i], line(p));
	}
}

/* ---- results ---- */

static void sort(u64 *v, int n)
{
	for (int i = 1; i < n; i++) {
		u64 x = v[i];
		int j = i;
		for (; j && v[j - 1] > x; j--)
			v[j] = v[j - 1];
		v[j] = x;
	}
}

/* Values come in tenths. */
static void result(const char *name, int cpu, const char *unit, u64 *v, int n)
{
	sort(v, n);
	u64 q[] = { v[n / 2], v[n / 10], v[n - 1 - n / 10], v[n - 1] };
	printf("R %s %d %s", name, cpu, unit);
	for (int i = 0; i < 4; i++)
		printf(" %llu.%llu", (unsigned long long)(q[i] / 10), (unsigned long long)(q[i] % 10));
	printf(" %d\n", n);
}

static void missing(const char *name, int cpu, const char *unit)
{
	printf("R %s %d %s n/a n/a n/a n/a 0\n", name, cpu, unit);
}

/* Batches of at least 5 ms, so reading the clock costs nothing. `rate` 0: ns for
 * one operation. Else: rate * operations / ns. */
static const char *just;	/* only this test, over and over: for the profiler */

static void run(const char *name, int cpu, const char *unit, int (*f)(u32), u64 rate)
{
	if (just && strcmp(name, just))
		return;
	u64 v[ROUNDS], t;
	u32 n = 1;
	for (;; n *= 2) {
		t = now();
		if (f(n)) {
			missing(name, cpu, unit);
			return;
		}
		t = now() - t;
		if (t >= BATCH_NS || n >= 1u << 24)
			break;
	}
	for (int i = 0; i < ROUNDS; i++) {
		t = now();
		f(n);
		t = now() - t;
		v[i] = rate ? n * rate * 10 / t : t * 10 / n;
	}
	result(name, cpu, unit, v, ROUNDS);
}

/* ---- tests ---- */

/* A chain of additions does one each cycle: it gives the real clock, and tells
 * whether the two kernels were compared at the same speed. */
#ifdef __aarch64__
#define ADD "add %0, %0, #1"
#else
#define ADD "add $1, %0"	/* only to try the program on the PC */
#endif

static int t_clock(u32 n)
{
	unsigned long x = n;
	while (n--)
		__asm__ volatile(".rept 1000\n\t" ADD "\n\t.endr" : "+r"(x));
	return 0;
}

static int t_syscall(u32 n)
{
	while (n--)
		syscall(__NR_getppid);
	return 0;
}

static int t_pipe(u32 n)
{
	char c = 0;
	while (n--)
		if (write(a[1], &c, 1) != 1 || read(b[0], &c, 1) != 1)
			return 1;
	return 0;
}

static int t_fork(u32 n)
{
	while (n--) {
		int p = fork();
		if (!p)
			_exit(0);
		if (p < 0 || waitpid(p, NULL, 0) != p)
			return 1;
	}
	return 0;
}

static int as_system;	/* memory as the kernel gives it to any program, huge pages or not */

static void *map(size_t size)
{
	void *p = mmap(NULL, size, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
	/* The two kernels have different rules for huge pages: none for both. */
	if (p != MAP_FAILED && !as_system)
		syscall(__NR_madvise, p, size, 15 /* MADV_NOHUGEPAGE */);
	return p;
}

static int t_fault(u32 n)
{
	/* Never more than 64 MB at once. */
	while (n) {
		u32 k = n > 16384 ? 16384 : n;
		volatile char *p = map((size_t)k * 4096);
		if (p == MAP_FAILED)
			return 1;
		for (u32 i = 0; i < k; i++)
			p[(size_t)i * 4096] = 1;
		munmap((void *)p, (size_t)k * 4096);
		n -= k;
	}
	return 0;
}

static int t_read(u32 n)
{
	for (u32 i = 0; i < n; i++)
		if (syscall(__NR_pread64, memfd, dst, 4096, (long)(i % 256) * 4096) != 4096)
			return 1;
	return 0;
}

static int t_copy(u32 n)
{
	for (u32 i = 0; i < n; i++) {
		const u64 *s = (const u64 *)(src + i % 16 * MB);
		u64 *d = (u64 *)(dst + i % 16 * MB);
		for (int k = 0; k < MB / 8; k += 8) {
			d[k] = s[k]; d[k + 1] = s[k + 1]; d[k + 2] = s[k + 2]; d[k + 3] = s[k + 3];
			d[k + 4] = s[k + 4]; d[k + 5] = s[k + 5]; d[k + 6] = s[k + 6]; d[k + 7] = s[k + 7];
		}
		__asm__ volatile("" : : "r"(d) : "memory");
	}
	return 0;
}

/* One random walk through all the lines of src: each step waits for the memory. */
static void make_chase(void)
{
	u32 lines = BUF / 64, x = 88172645;
	u32 *next = (u32 *)dst;
	for (u32 i = 0; i < lines; i++)
		next[i] = i;
	for (u32 i = lines - 1; i; i--) {
		x ^= x << 13; x ^= x >> 17; x ^= x << 5;
		u32 j = x % i, t = next[i];	/* j < i makes a single cycle */
		next[i] = next[j];
		next[j] = t;
	}
	for (u32 i = 0; i < lines; i++)
		*(u64 *)(src + (size_t)i * 64) = next[i];
}

static int t_chase(u32 n)
{
	static u64 at;
	while (n--)
		at = *(volatile u64 *)(src + at * 64);
	return 0;
}

static void pipes(const char *name, int cpu, int other)
{
	if (pipe(a) || pipe(b)) {
		missing(name, cpu, "ns");
		return;
	}
	int p = fork();
	if (!p) {
		char c;
		die_with_parent();
		pin(other);
		while (read(a[0], &c, 1) == 1)
			write(b[1], &c, 1);
		_exit(0);
	}
	if (p < 0)
		missing(name, cpu, "ns");
	else
		run(name, cpu, "ns", t_pipe, 0);
	if (p > 0) {
		kill(p, SIGKILL);
		waitpid(p, NULL, 0);
	}
	close(a[0]); close(a[1]); close(b[0]); close(b[1]);
}

/* How late a thread wakes up for each frame of the panel. */
static void wakeups(const char *name, int cpu, int fifo)
{
	static u64 v[TICKS];
	struct { int prio; } sp = { fifo ? 50 : 0 };
	if (syscall(__NR_sched_setscheduler, 0, fifo ? 1 : 0, &sp) < 0) {
		missing(name, cpu, "us");
		return;
	}
	prctl(PR_SET_TIMERSLACK, 1, 0, 0, 0);	/* back from real time Linux forgets it, since 6.13 */
	u64 next = now() + FRAME_NS;
	for (int i = 0; i < TICKS; i++) {
		struct timespec t = { .tv_sec = (long)(next / 1000000000ull), .tv_nsec = (long)(next % 1000000000ull) };
		clock_nanosleep(CLOCK_MONOTONIC, 1 /* TIMER_ABSTIME */, &t, NULL);
		u64 late = now() - next;
		v[i] = late / 100;	/* tenths of a microsecond */
		next += FRAME_NS;
		/* After a long stall the missed frames are not counted twice. */
		while (next < now())
			next += FRAME_NS;
	}
	sp.prio = 0;
	syscall(__NR_sched_setscheduler, 0, 0, &sp);
	result(name, cpu, "us", v, TICKS);
}

int main(int argc, char **argv)
{
	just = argc > 1 ? argv[1] : NULL;
	int alone = getpid() == 1, hog[MAXCPU];
	if (alone) {	/* in an emulator, with no init of its own */
		mkdir("/proc", 0755);
		mkdir("/sys", 0755);
		mount("proc", "/proc", "proc", 0, 0);
		mount("sysfs", "/sys", "sysfs", 0, 0);
	}
	setvbuf(stdout, NULL, _IOLBF, 0);
	char p[64];
	struct stat st;
	while (ncpu < MAXCPU && (snprintf(p, sizeof p, "/sys/devices/system/cpu/cpu%d", ncpu), !stat(p, &st)))
		ncpu++;
	if (!ncpu)
		ncpu = 1;
	u64 start = now();
	printf("I kbench 1\n");
	conditions("before");
	prctl(PR_SET_TIMERSLACK, 1, 0, 0, 0);

	src = map(BUF);
	dst = map(BUF);
	if (src == MAP_FAILED || dst == MAP_FAILED) {
		printf("out of memory\n");
		return 1;
	}
	memset(dst, 1, BUF);
	memfd = (int)syscall(__NR_memfd_create, "kbench", 0);
	if (memfd >= 0 && write(memfd, dst, MB) != MB)
		printf("I memfd short write\n");

	/* One core of each cluster: 0-3 are Cortex-A53, 4-7 Cortex-A73. */
	for (int cpu = 0; cpu < ncpu && cpu <= 4; cpu += 4) {
		if (pin(cpu)) {
			printf("I cpu%d cannot be used\n", cpu);
			continue;
		}
		for (u64 t = now(); now() - t < 300000000ull;)
			;	/* lets the governor reach its speed */
		run("clock", cpu, "MHz", t_clock, 1000000);
		run("syscall", cpu, "ns", t_syscall, 0);
		pipes("pipe_same_core", cpu, cpu);
		if (cpu + 1 < ncpu)
			pipes("pipe_two_cores", cpu, cpu + 1);
		run("fork_exit", cpu, "ns", t_fork, 0);
		run("page_fault", cpu, "ns", t_fault, 0);
		run("read_4k_cached", cpu, "ns", t_read, 0);
		make_chase();
		run("memory_latency", cpu, "ns", t_chase, 0);
		run("memory_copy", cpu, "MB/s", t_copy, (u64)MB * 1000);
		run("clock_end", cpu, "MHz", t_clock, 1000000);
	}
	/* The same two with the rules of each kernel, as the programs find them */
	munmap(src, BUF);
	munmap(dst, BUF);
	as_system = 1;
	char *own = map(BUF);
	if (own != MAP_FAILED) {
		memset(own, 1, BUF);
		for (int cpu = 0; cpu < ncpu && cpu <= 4; cpu += 4) {
			if (pin(cpu))
				continue;
			for (u64 t = now(); now() - t < 300000000ull;)
				;
			run("fork_as_system", cpu, "ns", t_fork, 0);
			run("fault_as_system", cpu, "ns", t_fault, 0);
		}
	}
	while (just && now() - start < 10000000000ull)
		for (int cpu = 0; cpu <= 4; cpu += 4)
			if (!pin(cpu))
				run("fork_exit", cpu, "ns", t_fork, 0);
	for (int busy = 0; !just && busy < 2; busy++) {
		for (int c = 0; busy && c < ncpu; c++)
			if (!(hog[c] = fork())) {
				die_with_parent();
				pin(c);
				for (;;)
					t_clock(1000);
			}
		for (int cpu = 0; cpu < ncpu && cpu <= 4; cpu += 4) {
			if (pin(cpu))
				continue;
			wakeups(busy ? "wake_busy" : "wake_idle", cpu, 0);
			wakeups(busy ? "wake_busy_fifo" : "wake_idle_fifo", cpu, 1);
		}
		for (int c = 0; busy && c < ncpu; c++)
			if (hog[c] > 0) {
				kill(hog[c], SIGKILL);
				waitpid(hog[c], NULL, 0);
			}
	}
	conditions("after");
	printf("I seconds %llu\nEND\n", (unsigned long long)((now() - start) / 1000000000ull));
	if (alone)
		reboot(LINUX_REBOOT_CMD_POWER_OFF);
	return 0;
}
