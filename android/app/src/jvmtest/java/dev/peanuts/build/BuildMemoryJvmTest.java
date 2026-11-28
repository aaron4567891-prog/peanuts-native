package dev.peanuts.build;

/**
 * PEANUTS: BuildMemory on the JVM: {@code <total MB> <free MB> <kills> <CpuCores workers> <fast cores>} prints "workers <n>", "xlate <n>" and "shader <n>" (the
 * plan's split / shader workers, its translator calls, and the shaders step's workers). Run by dm/tools/tests/test_android_buildmemory.py.
 */
public final class BuildMemoryJvmTest {
    public static void main(String[] a) {
        long total = Long.parseLong(a[0]), avail = Long.parseLong(a[1]);
        int kills = Integer.parseInt(a[2]), cpu = Integer.parseInt(a[3]), fast = Integer.parseInt(a[4]);
        BuildMemory.Plan p = BuildMemory.plan(total, avail, kills, cpu);
        System.out.println("workers " + p.workers);
        System.out.println("xlate " + p.xlate);
        System.out.println("shader " + BuildMemory.shaderWorkers(p, fast, total, avail, kills));
    }
}
