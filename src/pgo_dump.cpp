// Built only with REWOR_PGO_GENERATE. The game usually ends without running
// the profile runtime's exit handler, so a thread writes the profile every
// REWOR_PGO_DUMP_EVERY seconds while the game runs. Each write appends a full
// snapshot to LLVM_PROFILE_FILE; the last one holds the whole run.

#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <thread>

extern "C" int __llvm_profile_write_file(void);

namespace {

struct PgoDumper {
    PgoDumper() {
        const char* every = std::getenv("REWOR_PGO_DUMP_EVERY");
        if (!every) return;
        int secs = std::atoi(every);
        if (secs <= 0) return;
        std::thread([secs] {
            for (;;) {
                std::this_thread::sleep_for(std::chrono::seconds(secs));
                int r = __llvm_profile_write_file();
                std::fprintf(stderr, "[pgo] profile written (%d)\n", r);
            }
        }).detach();
    }
};

PgoDumper g_dumper;

}
