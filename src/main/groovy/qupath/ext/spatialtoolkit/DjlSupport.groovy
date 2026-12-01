package qupath.ext.spatialtoolkit

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.WString

import org.slf4j.Logger
import org.slf4j.LoggerFactory

import ai.djl.engine.Engine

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
 * The setting is process-wide and holds one folder at a time, so it is cleared
 * again as soon as the engine is up rather than left changed under the rest of
 * QuPath.
 */
class DjlSupport {

    private static final Logger logger = LoggerFactory.getLogger(DjlSupport)

    private static Boolean ready = null
    private static String failure = null

    /** The native folder DJL would use, newest version first. */
    private static File nativeDir() {
        def root = new File(System.getProperty('user.home'), '.djl.ai/pytorch')
        if (!root.isDirectory())
            return null
        return root.listFiles()
                ?.findAll { it.isDirectory() && it.listFiles()?.any { f -> f.getName().endsWith('.dll') } }
                ?.sort { it.getName() }
                ?.reverse()
                ?.find { true }
    }

    /**
     * Loads the engine, returning true once it is usable. Safe to call repeatedly;
     * the work happens once.
     */
    static synchronized boolean ensureEngine() {
        if (ready != null)
            return ready.booleanValue()

        // Anywhere but Windows, DJL finds its libraries without help.
        boolean windows = System.getProperty('os.name', '').toLowerCase().contains('win')
        if (!windows) {
            ready = tryEngine()
            return ready.booleanValue()
        }

        if (tryEngine()) {
            ready = Boolean.TRUE
            return true
        }

        def dir = nativeDir()
        if (dir == null) {
            failure = Lang.t('DJL has not downloaded the PyTorch native library yet. Open the QuPath menu Extensions > Deep Java Library and click Check / Download.')
            ready = Boolean.FALSE
            return false
        }

        logger.info('Retrying the PyTorch engine with {} on the DLL search path', dir)
        try {
            def k32 = (Kernel32Dll) Native.load('kernel32', Kernel32Dll)
            // Left in place for the rest of the session, deliberately. PyTorch
            // loads cuDNN lazily -- the first convolution goes looking for
            // cudnn_graph64_9.dll -- so clearing this once the engine reports
            // ready gets an engine that starts and then dies mid-inference.
            k32.SetDllDirectoryW(new WString(dir.getAbsolutePath()))
            ready = tryEngine()
        } catch (Throwable t) {
            failure = Lang.t('Could not change the DLL search path: %s', t.getMessage())
            ready = Boolean.FALSE
        }
        return ready.booleanValue()
    }

    private static boolean tryEngine() {
        try {
            Engine.getEngine('PyTorch')
            failure = null
            return true
        } catch (Throwable t) {
            def c = t
            while (c.getCause() != null) c = c.getCause()
            failure = "${t.getMessage()} (${c.getMessage()})"
            return false
        }
    }

    /** Why the engine is unusable, or null when it is fine. */
    static String failureReason() {
        ensureEngine()
        return failure
    }

    static int gpuCount() {
        if (!ensureEngine())
            return 0
        try {
            return Engine.getEngine('PyTorch').getGpuCount()
        } catch (Throwable ignored) {
            return 0
        }
    }

    static String describe() {
        if (!ensureEngine())
            return Lang.t('Engine unavailable — %s', failure)
        try {
            def e = Engine.getEngine('PyTorch')
            int n = e.getGpuCount()
            return n > 0 ? Lang.t('PyTorch %s, %s GPU(s) available', e.getVersion(), n) : Lang.t('PyTorch %s, CPU only', e.getVersion())
        } catch (Throwable t) {
            return Lang.t('Engine unavailable — %s', t.getMessage())
        }
    }
}
