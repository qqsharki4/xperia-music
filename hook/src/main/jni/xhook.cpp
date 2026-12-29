// Связывает LSPlant с приложением: Dobby ставит перехваты внутри ART, xDL находит его функции по именам.
#include <dobby.h>
#include <elf.h>
#include <fcntl.h>
#include <jni.h>
#include <sys/mman.h>
#include <unistd.h>

#include <memory>
#include <string>

#include "lsplant.hpp"
extern "C" {
#include "xdl.h"
}

namespace {
bool ready = false;

void *hook_native(void *target, void *replacement) {
    // Dobby правит код на месте, поэтому страницы с ним должны быть открыты на запись
    const auto page = static_cast<uintptr_t>(sysconf(_SC_PAGESIZE));
    const auto start = reinterpret_cast<uintptr_t>(target) & ~(page - 1);
    if (mprotect(reinterpret_cast<void *>(start), page * 2, PROT_READ | PROT_WRITE | PROT_EXEC) != 0 &&
        mprotect(reinterpret_cast<void *>(start), page, PROT_READ | PROT_WRITE | PROT_EXEC) != 0)
        return nullptr;
    void *original = nullptr;
    return DobbyHook(target, replacement, &original) == 0 ? original : nullptr;
}

// На эмуляторе с процессором Intel эта arm-библиотека работает через переводчик, а сам ART нет: трогать его нельзя
bool native_process() {
#if defined(__aarch64__)
    constexpr int own = EM_AARCH64;
#else
    constexpr int own = EM_X86_64;
#endif
    Elf64_Ehdr header{};
    const int fd = open("/proc/self/exe", O_RDONLY | O_CLOEXEC);
    if (fd < 0) return false;
    const bool ok = read(fd, &header, sizeof header) == sizeof header && header.e_machine == own;
    close(fd);
    return ok;
}

jboolean started(JNIEnv *, jclass) { return ready; }
jobject hook(JNIEnv *env, jobject self, jobject target, jobject callback) { return lsplant::Hook(env, target, self, callback); }
jboolean unhook(JNIEnv *env, jclass, jobject target) { return lsplant::UnHook(env, target); }
jboolean deopt(JNIEnv *env, jclass, jobject method) { return lsplant::Deoptimize(env, method); }
}  // namespace

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *) {
    JNIEnv *env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;
    jclass type = env->FindClass("icu/xperia/music/plugins/Hook");
    if (type == nullptr) return JNI_ERR;
    const JNINativeMethod methods[] = {
        {"started", "()Z", reinterpret_cast<void *>(started)},
        {"hook", "(Ljava/lang/reflect/Member;Ljava/lang/reflect/Method;)Ljava/lang/reflect/Method;", reinterpret_cast<void *>(hook)},
        {"unhook", "(Ljava/lang/reflect/Member;)Z", reinterpret_cast<void *>(unhook)},
        {"deopt", "(Ljava/lang/reflect/Member;)Z", reinterpret_cast<void *>(deopt)},
    };
    if (env->RegisterNatives(type, methods, 4) != JNI_OK) return JNI_ERR;

    if (!native_process()) return JNI_VERSION_1_6;
    std::unique_ptr<void, decltype(&xdl_close)> art{xdl_open("libart.so", XDL_DEFAULT), xdl_close};
    if (!art) return JNI_VERSION_1_6;
    lsplant::InitInfo info{};
    info.inline_hooker = hook_native;
    info.inline_unhooker = [](void *f) { return DobbyDestroy(f) == 0; };
    info.art_symbol_resolver = [&](std::string_view name) -> void * {
        const std::string s{name};
        void *found = xdl_sym(art.get(), s.c_str(), nullptr);
        return found != nullptr ? found : xdl_dsym(art.get(), s.c_str(), nullptr);
    };
    info.art_symbol_prefix_resolver = [&](std::string_view name) -> void * {
        const std::string s{name};
        void *found = xdl_sym(art.get(), s.c_str(), nullptr);
        return found != nullptr ? found : xdl_dsym_prefix(art.get(), s.c_str(), nullptr);
    };
    ready = lsplant::Init(env, info);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        ready = false;
    }
    return JNI_VERSION_1_6;
}
