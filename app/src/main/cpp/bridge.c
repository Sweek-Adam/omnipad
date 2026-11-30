// Native helpers used by the Shizuku user service (runs as the shell user).
// - uinput: create / feed / destroy the virtual gamepad
// - evdev : open, identify, grab and poll the Switch 1 Joy-Con input nodes
#include <jni.h>
#include <errno.h>
#include <fcntl.h>
#include <poll.h>
#include <string.h>
#include <unistd.h>
#include <linux/input.h>
#include <linux/uinput.h>

#define JNI(name) Java_com_omnipad_shell_Native_##name

JNIEXPORT jint JNICALL
JNI(uinputCreate)(JNIEnv *env, jclass clazz, jstring jname, jint bus, jint vendor,
                  jint product, jint version, jintArray jkeys, jintArray jaxes,
                  jintArray jprops, jstring jphys, jintArray jrels, jint ffEffects, jintArray jmsc) {
    // Read/write: force-feedback requests from games are read back from this fd.
    int fd = open("/dev/uinput", O_RDWR | O_NONBLOCK | O_CLOEXEC);
    if (fd < 0) return -errno;

    const char *phys = (*env)->GetStringUTFChars(env, jphys, NULL);
    ioctl(fd, UI_SET_PHYS, phys);
    (*env)->ReleaseStringUTFChars(env, jphys, phys);

    jsize np = (*env)->GetArrayLength(env, jprops);
    jint *props = (*env)->GetIntArrayElements(env, jprops, NULL);
    for (jsize i = 0; i < np; i++) ioctl(fd, UI_SET_PROPBIT, props[i]);
    (*env)->ReleaseIntArrayElements(env, jprops, props, JNI_ABORT);

    // Only declare the event types actually used, so a mouse is not mistaken for a joystick.
    if (ioctl(fd, UI_SET_EVBIT, EV_SYN) < 0) { int e = errno; close(fd); return -e; }
    if ((*env)->GetArrayLength(env, jkeys) > 0) ioctl(fd, UI_SET_EVBIT, EV_KEY);
    if ((*env)->GetArrayLength(env, jaxes) > 0) ioctl(fd, UI_SET_EVBIT, EV_ABS);
    jsize nr = (*env)->GetArrayLength(env, jrels);
    if (nr > 0) {
        ioctl(fd, UI_SET_EVBIT, EV_REL);
        jint *rels = (*env)->GetIntArrayElements(env, jrels, NULL);
        for (jsize i = 0; i < nr; i++) ioctl(fd, UI_SET_RELBIT, rels[i]);
        (*env)->ReleaseIntArrayElements(env, jrels, rels, JNI_ABORT);
    }

    jsize nk = (*env)->GetArrayLength(env, jkeys);
    jint *keys = (*env)->GetIntArrayElements(env, jkeys, NULL);
    for (jsize i = 0; i < nk; i++) ioctl(fd, UI_SET_KEYBIT, keys[i]);
    (*env)->ReleaseIntArrayElements(env, jkeys, keys, JNI_ABORT);

    jsize nm = (*env)->GetArrayLength(env, jmsc);
    if (nm > 0) {
        ioctl(fd, UI_SET_EVBIT, EV_MSC);
        jint *msc = (*env)->GetIntArrayElements(env, jmsc, NULL);
        for (jsize i = 0; i < nm; i++) ioctl(fd, UI_SET_MSCBIT, msc[i]);
        (*env)->ReleaseIntArrayElements(env, jmsc, msc, JNI_ABORT);
    }

    if (ffEffects > 0) {
        ioctl(fd, UI_SET_EVBIT, EV_FF);
        ioctl(fd, UI_SET_FFBIT, FF_RUMBLE);
        ioctl(fd, UI_SET_FFBIT, FF_GAIN);
    }

    // axes: [code, min, max, fuzz, flat, resolution] * n
    jsize na = (*env)->GetArrayLength(env, jaxes);
    jint *ax = (*env)->GetIntArrayElements(env, jaxes, NULL);
    for (jsize i = 0; i + 5 < na; i += 6) {
        ioctl(fd, UI_SET_ABSBIT, ax[i]);
        struct uinput_abs_setup abs;
        memset(&abs, 0, sizeof(abs));
        abs.code = (__u16) ax[i];
        abs.absinfo.minimum = ax[i + 1];
        abs.absinfo.maximum = ax[i + 2];
        abs.absinfo.fuzz = ax[i + 3];
        abs.absinfo.flat = ax[i + 4];
        abs.absinfo.resolution = ax[i + 5];
        if (ioctl(fd, UI_ABS_SETUP, &abs) < 0) {
            int e = errno;
            (*env)->ReleaseIntArrayElements(env, jaxes, ax, JNI_ABORT);
            close(fd); return -e;
        }
    }
    (*env)->ReleaseIntArrayElements(env, jaxes, ax, JNI_ABORT);

    struct uinput_setup setup;
    memset(&setup, 0, sizeof(setup));
    setup.id.bustype = (__u16) bus;
    setup.id.vendor = (__u16) vendor;
    setup.id.product = (__u16) product;
    setup.id.version = (__u16) version;
    setup.ff_effects_max = ffEffects > 0 ? (__u32) ffEffects : 0;
    const char *name = (*env)->GetStringUTFChars(env, jname, NULL);
    strncpy(setup.name, name, UINPUT_MAX_NAME_SIZE - 1);
    (*env)->ReleaseStringUTFChars(env, jname, name);

    if (ioctl(fd, UI_DEV_SETUP, &setup) < 0 || ioctl(fd, UI_DEV_CREATE) < 0) {
        int e = errno; close(fd); return -e;
    }
    return fd;
}

// events: [type, code, value] * n ; a SYN_REPORT is appended.
JNIEXPORT jint JNICALL
JNI(uinputEmit)(JNIEnv *env, jclass clazz, jint fd, jintArray jev) {
    jsize n = (*env)->GetArrayLength(env, jev);
    jint *ev = (*env)->GetIntArrayElements(env, jev, NULL);
    struct input_event buf[64];
    int count = 0;
    for (jsize i = 0; i + 2 < n && count < 63; i += 3) {
        memset(&buf[count], 0, sizeof(struct input_event));
        buf[count].type = (__u16) ev[i];
        buf[count].code = (__u16) ev[i + 1];
        buf[count].value = ev[i + 2];
        count++;
    }
    (*env)->ReleaseIntArrayElements(env, jev, ev, JNI_ABORT);
    memset(&buf[count], 0, sizeof(struct input_event));
    buf[count].type = EV_SYN;
    buf[count].code = SYN_REPORT;
    count++;
    ssize_t w = write(fd, buf, sizeof(struct input_event) * count);
    return w < 0 ? -errno : (jint) w;
}

JNIEXPORT void JNICALL
JNI(uinputDestroy)(JNIEnv *env, jclass clazz, jint fd) {
    ioctl(fd, UI_DEV_DESTROY);
    close(fd);
}

JNIEXPORT jint JNICALL
JNI(evdevOpen)(JNIEnv *env, jclass clazz, jstring jpath) {
    const char *path = (*env)->GetStringUTFChars(env, jpath, NULL);
    // Read/write so rumble effects can be sent back to the real controller.
    int fd = open(path, O_RDWR | O_NONBLOCK | O_CLOEXEC);
    if (fd < 0) fd = open(path, O_RDONLY | O_NONBLOCK | O_CLOEXEC);
    int e = errno;
    (*env)->ReleaseStringUTFChars(env, jpath, path);
    return fd < 0 ? -e : fd;
}

JNIEXPORT jint JNICALL
JNI(evdevGrab)(JNIEnv *env, jclass clazz, jint fd, jboolean grab) {
    return ioctl(fd, EVIOCGRAB, grab ? 1 : 0) < 0 ? -errno : 0;
}

// returns [bustype, vendor, product, version]
JNIEXPORT jintArray JNICALL
JNI(evdevId)(JNIEnv *env, jclass clazz, jint fd) {
    struct input_id id;
    memset(&id, 0, sizeof(id));
    ioctl(fd, EVIOCGID, &id);
    jint vals[4] = {id.bustype, id.vendor, id.product, id.version};
    jintArray out = (*env)->NewIntArray(env, 4);
    (*env)->SetIntArrayRegion(env, out, 0, 4, vals);
    return out;
}

JNIEXPORT jstring JNICALL
JNI(evdevName)(JNIEnv *env, jclass clazz, jint fd) {
    char name[256];
    memset(name, 0, sizeof(name));
    if (ioctl(fd, EVIOCGNAME(sizeof(name) - 1), name) < 0) name[0] = 0;
    return (*env)->NewStringUTF(env, name);
}

JNIEXPORT jstring JNICALL
JNI(evdevUniq)(JNIEnv *env, jclass clazz, jint fd) {
    char uniq[256];
    memset(uniq, 0, sizeof(uniq));
    if (ioctl(fd, EVIOCGUNIQ(sizeof(uniq) - 1), uniq) < 0) uniq[0] = 0;
    return (*env)->NewStringUTF(env, uniq);
}

JNIEXPORT jstring JNICALL
JNI(evdevPhys)(JNIEnv *env, jclass clazz, jint fd) {
    char phys[256];
    memset(phys, 0, sizeof(phys));
    if (ioctl(fd, EVIOCGPHYS(sizeof(phys) - 1), phys) < 0) phys[0] = 0;
    return (*env)->NewStringUTF(env, phys);
}

// true if the device advertises event `code` of `type` (EV_KEY / EV_ABS).
JNIEXPORT jboolean JNICALL
JNI(evdevHasCode)(JNIEnv *env, jclass clazz, jint fd, jint type, jint code) {
    unsigned char bits[KEY_MAX / 8 + 1];
    memset(bits, 0, sizeof(bits));
    if (ioctl(fd, EVIOCGBIT(type, sizeof(bits)), bits) < 0) return JNI_FALSE;
    if (code < 0 || code > KEY_MAX) return JNI_FALSE;
    return (bits[code / 8] & (1 << (code % 8))) ? JNI_TRUE : JNI_FALSE;
}

// returns [value, minimum, maximum, resolution] of an absolute axis
JNIEXPORT jintArray JNICALL
JNI(evdevAbsInfo)(JNIEnv *env, jclass clazz, jint fd, jint code) {
    struct input_absinfo info;
    memset(&info, 0, sizeof(info));
    ioctl(fd, EVIOCGABS(code), &info);
    jint vals[4] = {info.value, info.minimum, info.maximum, info.resolution};
    jintArray out = (*env)->NewIntArray(env, 4);
    (*env)->SetIntArrayRegion(env, out, 0, 4, vals);
    return out;
}

JNIEXPORT void JNICALL
JNI(closeFd)(JNIEnv *env, jclass clazz, jint fd) {
    close(fd);
}

// Polls all fds; fills out with [fdIndex, type, code, value] * n.
// A device that went away is reported as [fdIndex, -1, 0, 0].
// Returns the number of records written.
JNIEXPORT jint JNICALL
JNI(evdevPoll)(JNIEnv *env, jclass clazz, jintArray jfds, jint timeoutMs, jintArray jout) {
    jsize nfds = (*env)->GetArrayLength(env, jfds);
    jsize cap = (*env)->GetArrayLength(env, jout) / 4;
    if (nfds <= 0) { usleep(timeoutMs * 1000); return 0; }
    if (nfds > 16) nfds = 16;

    jint *fds = (*env)->GetIntArrayElements(env, jfds, NULL);
    struct pollfd p[16];
    for (int i = 0; i < nfds; i++) { p[i].fd = fds[i]; p[i].events = POLLIN; p[i].revents = 0; }
    (*env)->ReleaseIntArrayElements(env, jfds, fds, JNI_ABORT);

    int r = poll(p, nfds, timeoutMs);
    if (r <= 0) return 0;

    jint *out = (*env)->GetIntArrayElements(env, jout, NULL);
    int n = 0;
    for (int i = 0; i < nfds && n < cap; i++) {
        if (p[i].revents & (POLLERR | POLLHUP | POLLNVAL)) {
            out[n * 4] = i; out[n * 4 + 1] = -1; out[n * 4 + 2] = 0; out[n * 4 + 3] = 0;
            n++;
            continue;
        }
        if (!(p[i].revents & POLLIN)) continue;
        struct input_event ev[32];
        for (;;) {
            ssize_t got = read(p[i].fd, ev, sizeof(ev));
            if (got < 0) {
                if (errno == ENODEV && n < cap) {
                    out[n * 4] = i; out[n * 4 + 1] = -1; out[n * 4 + 2] = 0; out[n * 4 + 3] = 0;
                    n++;
                }
                break;
            }
            int cnt = (int) (got / sizeof(struct input_event));
            for (int k = 0; k < cnt && n < cap; k++) {
                out[n * 4] = i;
                out[n * 4 + 1] = ev[k].type;
                out[n * 4 + 2] = ev[k].code;
                out[n * 4 + 3] = ev[k].value;
                n++;
            }
            if (cnt < 32 || n >= cap) break;
        }
    }
    (*env)->ReleaseIntArrayElements(env, jout, out, 0);
    return n;
}

// ---------------------------------------------------------------------------------------------
// Force feedback

// Reads force-feedback requests sent by games to a virtual pad and completes the uinput upload /
// erase handshakes. Fills out with [kind, effectId, a, b, c] records:
//   1 upload (a = strong, b = weak, c = length ms), 2 erase,
//   3 play (a = repeat count, 0 = stop), 4 gain (a = 0..0xFFFF).
// Returns the number of records.
JNIEXPORT jint JNICALL
JNI(uinputPollFf)(JNIEnv *env, jclass clazz, jint fd, jint timeoutMs, jintArray jout) {
    struct pollfd p = {.fd = fd, .events = POLLIN, .revents = 0};
    if (poll(&p, 1, timeoutMs) <= 0 || !(p.revents & POLLIN)) return 0;

    jsize cap = (*env)->GetArrayLength(env, jout) / 5;
    jint *out = (*env)->GetIntArrayElements(env, jout, NULL);
    int n = 0;
    struct input_event ev;
    while (n < cap && read(fd, &ev, sizeof(ev)) == (ssize_t) sizeof(ev)) {
        jint *r = &out[n * 5];
        if (ev.type == EV_UINPUT && ev.code == UI_FF_UPLOAD) {
            struct uinput_ff_upload up;
            memset(&up, 0, sizeof(up));
            up.request_id = (__u32) ev.value;
            if (ioctl(fd, UI_BEGIN_FF_UPLOAD, &up) < 0) continue;
            up.retval = 0;
            if (up.effect.type == FF_RUMBLE) {
                r[0] = 1; r[1] = up.effect.id;
                r[2] = up.effect.u.rumble.strong_magnitude;
                r[3] = up.effect.u.rumble.weak_magnitude;
                r[4] = up.effect.replay.length;
                n++;
            } else {
                up.retval = -EINVAL; // only rumble is declared
            }
            ioctl(fd, UI_END_FF_UPLOAD, &up);
        } else if (ev.type == EV_UINPUT && ev.code == UI_FF_ERASE) {
            struct uinput_ff_erase er;
            memset(&er, 0, sizeof(er));
            er.request_id = (__u32) ev.value;
            if (ioctl(fd, UI_BEGIN_FF_ERASE, &er) < 0) continue;
            er.retval = 0;
            ioctl(fd, UI_END_FF_ERASE, &er);
            r[0] = 2; r[1] = (jint) er.effect_id; r[2] = r[3] = r[4] = 0;
            n++;
        } else if (ev.type == EV_FF && ev.code == FF_GAIN) {
            r[0] = 4; r[1] = 0; r[2] = ev.value; r[3] = r[4] = 0;
            n++;
        } else if (ev.type == EV_FF) {
            r[0] = 3; r[1] = ev.code; r[2] = ev.value; r[3] = r[4] = 0;
            n++;
        }
    }
    (*env)->ReleaseIntArrayElements(env, jout, out, 0);
    return n;
}

// One rumble effect id per real controller fd.
#define MAX_FDS 1024
static int rumble_ids[MAX_FDS];
static int rumble_ids_init = 0;

// Plays (or stops, when both magnitudes are 0) a rumble effect on a real controller's evdev node.
JNIEXPORT jint JNICALL
JNI(evdevRumble)(JNIEnv *env, jclass clazz, jint fd, jint strong, jint weak, jint lengthMs) {
    if (fd < 0 || fd >= MAX_FDS) return -EBADF;
    if (!rumble_ids_init) {
        for (int i = 0; i < MAX_FDS; i++) rumble_ids[i] = -1;
        rumble_ids_init = 1;
    }
    struct input_event play;
    memset(&play, 0, sizeof(play));
    play.type = EV_FF;
    if (strong <= 0 && weak <= 0) {
        if (rumble_ids[fd] < 0) return 0;
        play.code = (__u16) rumble_ids[fd];
        play.value = 0;
        return write(fd, &play, sizeof(play)) < 0 ? -errno : 0;
    }
    struct ff_effect e;
    memset(&e, 0, sizeof(e));
    e.type = FF_RUMBLE;
    e.id = (__s16) rumble_ids[fd];
    e.u.rumble.strong_magnitude = (__u16) (strong > 0xFFFF ? 0xFFFF : strong);
    e.u.rumble.weak_magnitude = (__u16) (weak > 0xFFFF ? 0xFFFF : weak);
    e.replay.length = (__u16) (lengthMs > 0xFFFF ? 0xFFFF : (lengthMs < 0 ? 0 : lengthMs));
    if (ioctl(fd, EVIOCSFF, &e) < 0) {
        // A stale id (fd reused by another device) is refused: retry once as a new effect.
        if (e.id < 0) return -errno;
        e.id = -1;
        if (ioctl(fd, EVIOCSFF, &e) < 0) { rumble_ids[fd] = -1; return -errno; }
    }
    rumble_ids[fd] = e.id;
    play.code = (__u16) e.id;
    play.value = 1;
    return write(fd, &play, sizeof(play)) < 0 ? -errno : 0;
}

// Forgets the rumble effect of a closed fd (fd numbers are reused).
JNIEXPORT void JNICALL
JNI(evdevForgetRumble)(JNIEnv *env, jclass clazz, jint fd) {
    if (rumble_ids_init && fd >= 0 && fd < MAX_FDS) rumble_ids[fd] = -1;
}
