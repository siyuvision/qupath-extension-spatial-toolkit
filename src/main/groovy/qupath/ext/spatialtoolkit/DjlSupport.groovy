package qupath.ext.spatialtoolkit

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.WString

import org.slf4j.Logger
import org.slf4j.LoggerFactory

import ai.djl.Device
import ai.djl.engine.Engine
import ai.djl.util.Utils

/** Just the one Win32 call needed to make the loader look in a given folder. */
interface Kernel32Dll extends Library {
    boolean SetDllDirectoryW(WString path)
}

/**
 * Gets the PyTorch engine loaded on Windows.
 *
 * DJL loads torch_cuda.dll by absolute path, but that DLL imports around thirty
 * siblings from the same folder, and Windows will not look there unless the
 * folder is on the DLL search path. So loading fails with "Can't find dependent
 * libraries" even though every file is present -- putting the folder on PATH
 * before starting the JVM fixes it, which is no use once QuPath is running.
 *
 * SetDllDirectory adds exactly that folder for the current process. Measured on
 * this machine: without it the engine will not start at all; with it the engine
 * reports PyTorch 2.7.1, one GPU, CUDA available, and a tensor really does
 * allocate on gpu(0).
 *
 * SetDefaultDllDirectories plus AddDllDirectory looks like the more modern
 * equivalent and is worse: the engine starts but CUDA disappears, because
 * restricting the search order also hides the driver's own nvcuda.dll. Only
 * SetDllDirectory is used here for that reason.
 *
 * The setting is process-wide and holds one folder at a time. It stays in
 * place after the engine starts because cuDNN can load during inference.
 *
 * On every platform it also downloads PyTorch when asked to, which QuPath's
 * offline mode otherwise prevents, and retries a failed engine on the next
 * call so that a download made meanwhile is picked up without a restart.
 */
class DjlSupport {

    private static final Logger logger = LoggerFactory.getLogger(DjlSupport)

    enum InferenceDevice {
        CPU('CPU', Device.cpu()),
        CUDA('NVIDIA CUDA', Device.gpu()),
        MPS('Apple MPS', Device.of('mps', -1))

        final String label
        final Device device

        InferenceDevice(String label, Device device) {
            this.label = label
            this.device = device
        }

        @Override
        String toString() {
            return label
        }
    }

    /**
     * Only success is remembered. A failure is retried on the next call, because
     * the usual cause -- PyTorch not downloaded yet -- goes away once the user
     * downloads it, and that must not need a QuPath restart.
     */
    private static boolean ready = false
    private static boolean attempted = false
    private static String failure = null

    /** QuPath sets this to true at startup; see tryEngine. */
    private static final String OFFLINE = 'ai.djl.offline'

    /** Native libraries DJL may have downloaded, by platform. */
    private static final List<String> NATIVE_SUFFIXES = ['.dll', '.so', '.dylib']

    /** The native folder DJL would use, newest version first, or null when nothing is downloaded. */
    private static File nativeDir() {
        File root
        try {
            root = Utils.getEngineCacheDir('pytorch').toFile()
        } catch (Throwable ignored) {
            root = new File(System.getProperty('user.home'), '.djl.ai/pytorch')
        }
        if (!root.isDirectory())
            return null
        return root.listFiles()
                ?.findAll { it.isDirectory() && it.listFiles()?.any { f -> NATIVE_SUFFIXES.any { f.getName().endsWith(it) } } }
                ?.sort { it.getName() }
                ?.reverse()
                ?.find { true }
    }

    /**
     * True when PyTorch's native library is on disk, or the user points DJL at
     * their own copy. False means the engine can only start after a download.
     */
    static boolean isDownloaded() {
        return nativeDir() != null || System.getenv('PYTORCH_LIBRARY_PATH')
    }

    /**
     * Loads the engine, returning true once it is usable. Never downloads:
     * QuPath runs DJL in offline mode, so a missing PyTorch fails here and
     * {@link #ensureEngine(boolean)} with true is the way to fetch it.
     */
    static synchronized boolean ensureEngine() {
        return ensureEngine(false)
    }

    /**
     * Loads the engine, returning true once it is usable. With download true,
     * DJL may fetch PyTorch (about 200 MB on CPU, more with CUDA) when it is not
     * on disk yet. Cheap once the engine is up; a failure is tried again on the
     * next call.
     */
    static synchronized boolean ensureEngine(boolean download) {
        if (ready)
            return true
        attempted = true
        ready = load(download)
        if (ready)
            failure = null
        return ready
    }

    private static boolean load(boolean download) {
        if (tryEngine(download))
            return true

        def dir = nativeDir()
        if (dir == null) {
            // Without a download, the real message is DJL saying it cannot write
            // its index in offline mode, which tells the user nothing. After a
            // download attempt, keep DJL's message: that is the network error.
            if (!download)
                failure = Lang.t('PyTorch has not been downloaded yet. The first segmentation offers to download it, or use the QuPath menu Extensions > Deep Java Library > Check / Download.')
            return false
        }

        // Anywhere but Windows, DJL finds its libraries without help.
        boolean windows = System.getProperty('os.name', '').toLowerCase(Locale.ROOT).contains('win')
        if (!windows)
            return false

        logger.info('Retrying the PyTorch engine with {} on the DLL search path', dir)
        try {
            def k32 = (Kernel32Dll) Native.load('kernel32', Kernel32Dll)
            // Left in place for the rest of the session, deliberately. PyTorch
            // loads cuDNN lazily -- the first convolution goes looking for
            // cudnn_graph64_9.dll -- so clearing this once the engine reports
            // ready gets an engine that starts and then dies mid-inference.
            k32.SetDllDirectoryW(new WString(dir.getAbsolutePath()))
        } catch (Throwable t) {
            failure = Lang.t('Could not change the DLL search path: %s', t.getMessage())
            return false
        }
        return tryEngine(false)
    }

    /**
     * QuPath sets ai.djl.offline to true at startup, which stops DJL from
     * fetching PyTorch. Lifting it for one call is what QuPath's own
     * DjlTools.getEngine(name, true) does; the previous value is put back.
     */
    private static boolean tryEngine(boolean download) {
        String previous = System.getProperty(OFFLINE)
        try {
            if (download)
                System.setProperty(OFFLINE, 'false')
            Engine.getEngine('PyTorch')
            failure = null
            return true
        } catch (Throwable t) {
            def c = t
            while (c.getCause() != null) c = c.getCause()
            failure = "${t.getMessage()} (${c.getMessage()})"
            return false
        } finally {
            if (download) {
                if (previous == null)
                    System.clearProperty(OFFLINE)
                else
                    System.setProperty(OFFLINE, previous)
            }
        }
    }

    /** Why the engine is unusable, or null when it is fine. */
    static synchronized String failureReason() {
        if (!attempted)
            ensureEngine()
        return ready ? null : failure
    }

    static List<InferenceDevice> availableDevices() {
        if (!ensureEngine())
            return [InferenceDevice.CPU]
        return availableDevices(Engine.getEngine('PyTorch'),
                System.getProperty('os.name', ''), System.getProperty('os.arch', ''))
    }

    static List<InferenceDevice> availableDevices(Engine engine, String osName, String architecture) {
        boolean appleSilicon = osName.toLowerCase(Locale.ROOT).startsWith('mac') &&
                (architecture.toLowerCase(Locale.ROOT) in ['aarch64', 'arm64'])
        try {
            if (appleSilicon) {
                // DJL's GPU count probes CUDA. Test MPS using the native PyTorch
                // runtime that will actually load and run InstanSeg's model.
                verifyMps(engine)
                return [InferenceDevice.CPU, InferenceDevice.MPS]
            }
            if (engine.getGpuCount() > 0)
                return [InferenceDevice.CPU, InferenceDevice.CUDA]
        } catch (Exception | LinkageError e) {
            logger.debug('Could not verify the PyTorch accelerator', e)
        }
        return [InferenceDevice.CPU]
    }

    static void verifyMps(Engine engine) {
        try (def manager = engine.newBaseManager(InferenceDevice.MPS.device)) {
            def tensor = manager.create([1.0f] as float[])
            if (tensor.getDevice().getDeviceType() != 'mps' || tensor.toFloatArray()[0] != 1.0f)
                throw new IllegalStateException(Lang.t('PyTorch could not verify a tensor on Apple MPS.'))
        }
    }

    static void verifyMps() {
        verifyMps(Engine.getEngine('PyTorch'))
    }

    static String describe(List<InferenceDevice> devices) {
        String reason = failureReason()
        if (reason != null)
            return Lang.t('Engine unavailable — %s', reason)
        return Lang.t('PyTorch %s — available: %s', Engine.getEngine('PyTorch').getVersion(), devices.join(', '))
    }
}
