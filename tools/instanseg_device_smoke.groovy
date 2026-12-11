// Run with the QuPath 0.7 app/* and the candidate shadow JAR on the classpath.
import ai.djl.Device
import ai.djl.engine.Engine
import ai.djl.ndarray.NDArray
import ai.djl.ndarray.NDManager

import qupath.ext.spatialtoolkit.DjlSupport
import qupath.ext.spatialtoolkit.DjlSupport.InferenceDevice
import qupath.ext.spatialtoolkit.shaded.instanseg.InstanSeg

import static qupath.ext.spatialtoolkit.DjlSupport.InferenceDevice.*

def reportedDevice = Device.of('mps', 0)
int mpsProbes = 0
int cudaProbes = 0
int managerCloses = 0
int cudaCount = 1
boolean mpsThrows = false

def tensor = [
        getDevice: { reportedDevice },
        toFloatArray: { [1.0f] as float[] }
] as NDArray
def manager = [
        create: { float[] values ->
            assert values.toList() == [1.0f]
            if (mpsThrows)
                throw new UnsupportedOperationException('simulated MPS allocation failure')
            return tensor
        },
        close: { ++managerCloses }
] as NDManager

def engine = [
        getGpuCount: { ++cudaProbes; cudaCount },
        newBaseManager: { Device device ->
            ++mpsProbes
            assert device == Device.of('mps', -1)
            return manager
        }
] as Engine

assert DjlSupport.availableDevices(engine, 'Mac OS X', 'aarch64') == [CPU, MPS]
assert DjlSupport.availableDevices(engine, 'macOS', 'arm64') == [CPU, MPS]
assert cudaProbes == 0
assert mpsProbes == 2 && managerCloses == 2

reportedDevice = Device.cpu()
assert DjlSupport.availableDevices(engine, 'Mac OS X', 'aarch64') == [CPU]
try {
    DjlSupport.verifyMps(engine)
    throw new AssertionError('Expected a CPU tensor to fail MPS verification')
} catch (IllegalStateException expected) {
    assert expected.message.contains('Apple MPS')
}

mpsThrows = true
assert DjlSupport.availableDevices(engine, 'Mac OS X', 'aarch64') == [CPU]
assert mpsProbes == 5 && managerCloses == 5
assert cudaProbes == 0

assert DjlSupport.availableDevices(engine, 'Windows 11', 'aarch64') == [CPU, CUDA]
assert DjlSupport.availableDevices(engine, 'Mac OS X', 'x86_64') == [CPU, CUDA]
cudaCount = 0
assert DjlSupport.availableDevices(engine, 'Linux', 'amd64') == [CPU]
assert cudaProbes == 3
assert mpsProbes == 5

// The candidate contains the relocated builder overload used by the panel.
assert InferenceDevice.values()*.device*.deviceType == ['cpu', 'gpu', 'mps']
assert InstanSeg.Builder.getMethod('device', Device).returnType == InstanSeg.Builder
println 'InstanSeg device checks passed'
