// SPDX-License-Identifier: GPL-3.0-or-later
#include <jni.h>
#include <climits>
#include <memory>
#include <string>
#include <vector>
#include <queue>
#include <unordered_map>
#include <mutex>
#include <atomic>
#include <map>

#include "AhoCorasick.h"
#include "io_github_muntashirakon_algo_AhoCorasick.h"

static std::mutex mutex;
static std::atomic<long long> lastId(0);
static std::map<long long, std::shared_ptr<AhoCorasick>> instances;

extern "C"
JNIEXPORT jlong JNICALL
Java_io_github_muntashirakon_algo_AhoCorasick_createNative(JNIEnv *env, jobject,
                                                           jobjectArray patternArray) {
    if (patternArray == nullptr) {
        return 0;
    }
    jsize len = env->GetArrayLength(patternArray);
    std::vector<std::string> patterns(len);
    for (jsize i = 0; i < len; ++i) {
        auto jstr = (jstring) env->GetObjectArrayElement(patternArray, i);
        if (env->ExceptionCheck()) {
            return 0;
        }
        if (jstr == nullptr) {
            continue;
        }
        const char *chars = env->GetStringUTFChars(jstr, nullptr);
        if (chars != nullptr) {
            // Constructing std::string from a null pointer is undefined behaviour;
            // GetStringUTFChars returns null on allocation failure.
            patterns[i] = chars;
            env->ReleaseStringUTFChars(jstr, chars);
        }
        env->DeleteLocalRef(jstr);
    }

    auto ac = std::make_shared<AhoCorasick>();
    ac->buildTrie(patterns);
    ac->buildFailureLinks();

    long long id = ++lastId;
    {
        std::lock_guard<std::mutex> lock(mutex);
        instances[id] = std::move(ac);
    }
    return (jlong) id;
}

extern "C"
JNIEXPORT jintArray JNICALL
Java_io_github_muntashirakon_algo_AhoCorasick_searchNative(JNIEnv *env, jobject,
                                                           jlong instance_id, jstring text) {
    if (text == nullptr) {
        return env->NewIntArray(0);
    }
    std::shared_ptr<AhoCorasick> ac;
    {
        std::lock_guard<std::mutex> lock(mutex);
        auto it = instances.find(instance_id);
        if (it == instances.end()) return nullptr;
        ac = it->second;
    }
    const char *ctext = env->GetStringUTFChars(text, nullptr);
    if (ctext == nullptr) {
        // Allocation failure: return an empty result rather than dereferencing null.
        return env->NewIntArray(0);
    }
    std::string input(ctext);
    env->ReleaseStringUTFChars(text, ctext);

    std::vector<int> matches = ac->search(input);
    jsize count = matches.size() > static_cast<size_t>(INT_MAX)
            ? INT_MAX
            : static_cast<jsize>(matches.size());
    jintArray result = env->NewIntArray(count);
    if (result == nullptr) {
        return nullptr;
    }
    if (count > 0) {
        env->SetIntArrayRegion(result, 0, count, matches.data());
    }
    return result;
}

extern "C"
JNIEXPORT void JNICALL
Java_io_github_muntashirakon_algo_AhoCorasick_destroyNative(JNIEnv *, jobject,
                                                            jlong instance_id) {
    std::shared_ptr<AhoCorasick> removed;
    {
        std::lock_guard<std::mutex> lock(mutex);
        auto it = instances.find(instance_id);
        if (it != instances.end()) {
            removed = std::move(it->second);
            instances.erase(it);
        }
    }
}
