package com.camarasc.framebus

import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.invoke.MethodHandle

/** Las pocas funciones de Windows que hacen falta para leer memoria de otro proceso. */
internal object SharedMemory {
    private const val FILE_MAP_READ_WRITE = 0x0006
    private const val SYNCHRONIZE = 0x0010_0000
    private const val WAIT_OBJECT_0 = 0
    private const val MEMORY_INFO_BYTES = 48L
    private const val REGION_SIZE_AT = 24L
    private val kernel = SymbolLookup.libraryLookup("kernel32.dll", Arena.global())
    private val openFileMapping = find("OpenFileMappingW", FunctionDescriptor.of(ADDRESS, JAVA_INT, JAVA_INT, ADDRESS))
    private val openEvent = find("OpenEventW", FunctionDescriptor.of(ADDRESS, JAVA_INT, JAVA_INT, ADDRESS))
    private val mapView = find("MapViewOfFile", FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_LONG))
    private val unmapView = find("UnmapViewOfFile", FunctionDescriptor.of(JAVA_INT, ADDRESS))
    private val closeHandle = find("CloseHandle", FunctionDescriptor.of(JAVA_INT, ADDRESS))
    private val waitForObject = find("WaitForSingleObject", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT))
    private val virtualQuery = find("VirtualQuery", FunctionDescriptor.of(JAVA_LONG, ADDRESS, ADDRESS, JAVA_LONG))
    private val tickCount = find("GetTickCount64", FunctionDescriptor.of(JAVA_LONG))

    private fun find(
        name: String,
        shape: FunctionDescriptor,
    ): MethodHandle = Linker.nativeLinker().downcallHandle(kernel.findOrThrow(name), shape)

    fun openMapping(name: String): MemorySegment? = openNamed(openFileMapping, FILE_MAP_READ_WRITE, name)

    fun openEvent(name: String): MemorySegment? = openNamed(openEvent, SYNCHRONIZE, name)

    /** Nulo si no se pudo. */
    fun map(mapping: MemorySegment): MemorySegment? {
        val view = mapView.invokeWithArguments(mapping, FILE_MAP_READ_WRITE, 0, 0, 0L) as MemorySegment
        return view.orNull()?.reinterpret(regionBytes(view))
    }

    /** Cuánta memoria hay en [view], según Windows. */
    private fun regionBytes(view: MemorySegment): Long =
        Arena.ofConfined().use { arena ->
            val info = arena.allocate(MEMORY_INFO_BYTES, Long.SIZE_BYTES.toLong())
            virtualQuery.invokeWithArguments(view, info, MEMORY_INFO_BYTES)
            info.get(JAVA_LONG, REGION_SIZE_AT)
        }

    fun unmap(view: MemorySegment) {
        unmapView.invokeWithArguments(view)
    }

    fun close(handle: MemorySegment) {
        closeHandle.invokeWithArguments(handle)
    }

    fun await(
        event: MemorySegment,
        timeoutMs: Int,
    ): Boolean = waitForObject.invokeWithArguments(event, timeoutMs) as Int == WAIT_OBJECT_0

    fun uptimeMs(): Long = tickCount.invokeWithArguments() as Long

    private fun openNamed(
        function: MethodHandle,
        access: Int,
        name: String,
    ): MemorySegment? =
        Arena.ofConfined().use { arena ->
            (function.invokeWithArguments(access, 0, arena.allocateFrom(name, Charsets.UTF_16LE)) as MemorySegment).orNull()
        }

    private fun MemorySegment.orNull() = takeIf { it.address() != 0L }
}
