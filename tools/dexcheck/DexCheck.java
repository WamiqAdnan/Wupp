import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.analysis.AnalyzedInstruction;
import com.android.tools.smali.dexlib2.analysis.ClassPath;
import com.android.tools.smali.dexlib2.analysis.ClassProvider;
import com.android.tools.smali.dexlib2.analysis.DexClassProvider;
import com.android.tools.smali.dexlib2.analysis.MethodAnalyzer;
import com.android.tools.smali.dexlib2.analysis.RegisterType;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.MultiDexContainer;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ThreeRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.util.MethodUtil;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Reads the code that ends up in a release APK and stops the build if Android would refuse it.
 *
 * R8, which shrinks release builds, has produced code that Android rejects with a VerifyError the
 * moment it's used (#825: opening any chat crashed). Tests don't notice, because they run on code
 * R8 never touched. Two checks:
 *
 * 1. Registers. Every instruction must read a register holding the kind of value it needs: one
 *    word, both halves of a long, or an object. This is the part of Android's verifier that R8's
 *    register mix-ups run into. It's not the whole verifier.
 * 2. Size. A function with parameters may use at most 255 registers. Most instructions can't
 *    reach past that, and that's where R8 went wrong.
 *
 * Release builds run it by themselves (checkReleaseDex in app/build.gradle.kts). By hand:
 * java -cp <dexlib2 and guava> DexCheck.java <apk, .dex files or a folder of them> [mapping.txt]
 */
public class DexCheck {
    private static final int REGISTER_LIMIT = 255;

    /** Above this many code units Android doesn't compile a function ahead of time, so it runs slowly. */
    private static final int SLOW_CODE_UNITS = 10_000;

    private enum Kind { WORD, WIDE, OBJECT, WORD_OR_OBJECT }

    private record Read(int register, Kind kind) {}

    private record Size(String method, int registers, int codeUnits, int parameters) {}

    public static void main(String[] args) throws Exception {
        List<DexFile> dexFiles = new ArrayList<>();
        Path mapping = null;
        for (String arg : args) {
            if (arg.endsWith(".txt")) mapping = Path.of(arg);
            else dexFiles.addAll(load(new File(arg)));
        }
        Names names = new Names(mapping);
        List<ClassProvider> providers = new ArrayList<>();
        for (DexFile dex : dexFiles) providers.add(new DexClassProvider(dex));
        ClassPath classPath = new ClassPath(providers);

        List<Method> methods = new ArrayList<>();
        for (DexFile dex : dexFiles) {
            for (ClassDef c : dex.getClasses()) c.getMethods().forEach(m -> { if (m.getImplementation() != null) methods.add(m); });
        }
        if (methods.isEmpty()) throw new IllegalStateException("No code found in " + String.join(" ", args));

        List<String> problems = Collections.synchronizedList(new ArrayList<>());
        List<Size> sizes = Collections.synchronizedList(new ArrayList<>());
        methods.parallelStream().forEach(m -> {
            String name = names.of(m);
            String problem = firstBadRead(classPath, m);
            if (problem != null) problems.add(name + "\n    " + problem);

            MethodImplementation code = m.getImplementation();
            int units = 0;
            for (Instruction i : code.getInstructions()) units += i.getCodeUnits();
            int parameters = MethodUtil.getParameterRegisterCount(m);
            sizes.add(new Size(name, code.getRegisterCount(), units, parameters));
            if (code.getRegisterCount() > REGISTER_LIMIT && parameters > 0) {
                problems.add(name + "\n    uses " + code.getRegisterCount() + " registers, " + REGISTER_LIMIT
                    + " is the most that's safe. Split it into smaller functions.");
            }
        });

        System.out.println("Checked " + methods.size() + " functions. The biggest:");
        sizes.stream().sorted(Comparator.comparingInt(Size::registers).reversed()).limit(12).forEach(s ->
            System.out.printf("  %4d registers %6d code units  %s%n", s.registers, s.codeUnits, s.method));
        System.out.println("Too long for Android to compile ahead of time:");
        sizes.stream().filter(s -> s.codeUnits > SLOW_CODE_UNITS && s.parameters > 0)
            .sorted(Comparator.comparingInt(Size::codeUnits).reversed()).forEach(s ->
                System.out.printf("  %4d registers %6d code units  %s%n", s.registers, s.codeUnits, s.method));

        if (!problems.isEmpty()) {
            Collections.sort(problems);
            System.err.println("\n" + problems.size() + " problem(s). Android would refuse this code, or R8 is likely to break it:");
            problems.forEach(p -> System.err.println("  " + p));
            System.exit(1);
        }
        System.out.println("No problems.");
    }

    private static List<DexFile> load(File input) throws Exception {
        List<DexFile> out = new ArrayList<>();
        if (input.isDirectory()) {
            try (Stream<Path> files = Files.walk(input.toPath())) {
                for (Path p : files.filter(f -> f.toString().endsWith(".dex")).sorted().toList()) {
                    out.add(DexFileFactory.loadDexFile(p.toFile(), Opcodes.getDefault()));
                }
            }
            return out;
        }
        if (input.getName().endsWith(".dex")) {
            out.add(DexFileFactory.loadDexFile(input, Opcodes.getDefault()));
            return out;
        }
        MultiDexContainer<? extends DexFile> apk = DexFileFactory.loadDexContainer(input, Opcodes.getDefault());
        for (String entry : apk.getDexEntryNames()) out.add(apk.getEntry(entry).getDexFile());
        return out;
    }

    /** The first instruction that reads a register holding the wrong kind of value, or null. */
    private static String firstBadRead(ClassPath classPath, Method method) {
        MethodAnalyzer analyzer = new MethodAnalyzer(classPath, method, null, false);
        if (analyzer.getAnalysisException() != null) {
            return "can't be read: " + analyzer.getAnalysisException().getMessage();
        }
        int at = 0;
        for (AnalyzedInstruction analyzed : analyzer.getAnalyzedInstructions()) {
            Instruction instruction = analyzed.getInstruction();
            // Code nothing jumps to is never looked at by Android either.
            boolean reached = analyzed.getInstructionIndex() == 0 || analyzed.getPredecessorCount() > 0;
            if (reached) {
                for (Read read : reads(instruction)) {
                    RegisterType low = analyzed.getPreInstructionRegisterType(read.register);
                    RegisterType high = read.kind == Kind.WIDE
                        ? analyzed.getPreInstructionRegisterType(read.register + 1) : null;
                    if (!fits(read.kind, low, high)) {
                        return String.format("[0x%x] %s needs %s in v%d, which holds %s%s", at,
                            instruction.getOpcode().name, read.kind, read.register, low, high == null ? "" : " and " + high);
                    }
                }
            }
            at += instruction.getCodeUnits();
        }
        return null;
    }

    private static boolean fits(Kind kind, RegisterType low, RegisterType high) {
        return switch (kind) {
            case WORD -> isWord(low);
            case OBJECT -> isObject(low);
            case WORD_OR_OBJECT -> isWord(low) || isObject(low);
            case WIDE -> (low.category == RegisterType.LONG_LO && high.category == RegisterType.LONG_HI)
                || (low.category == RegisterType.DOUBLE_LO && high.category == RegisterType.DOUBLE_HI);
        };
    }

    private static boolean isWord(RegisterType t) {
        return t.category >= RegisterType.NULL && t.category <= RegisterType.FLOAT;
    }

    private static boolean isObject(RegisterType t) {
        return t.category == RegisterType.NULL || t.category == RegisterType.REFERENCE
            || t.category == RegisterType.UNINIT_REF || t.category == RegisterType.UNINIT_THIS;
    }

    private static List<Read> reads(Instruction i) {
        String op = i.getOpcode().name;
        List<Read> out = new ArrayList<>();
        if (op.startsWith("invoke-") || op.startsWith("filled-new-array")) {
            call(i, op, out);
            return out;
        }
        int a = i instanceof OneRegisterInstruction r ? r.getRegisterA() : -1;
        int b = i instanceof TwoRegisterInstruction r ? r.getRegisterB() : -1;
        int c = i instanceof ThreeRegisterInstruction r ? r.getRegisterC() : -1;

        if (op.startsWith("move-result") || op.equals("move-exception") || op.startsWith("const")
            || op.startsWith("sget") || op.equals("new-instance") || op.startsWith("goto")
            || op.equals("nop") || op.equals("return-void")) {
            return out;
        }
        if (op.startsWith("move-wide")) add(out, b, Kind.WIDE);
        else if (op.startsWith("move-object")) add(out, b, Kind.OBJECT);
        else if (op.startsWith("move")) add(out, b, Kind.WORD);
        else if (op.equals("return")) add(out, a, Kind.WORD);
        else if (op.equals("return-wide")) add(out, a, Kind.WIDE);
        else if (op.equals("return-object") || op.startsWith("monitor-") || op.equals("check-cast")
            || op.equals("throw") || op.equals("fill-array-data")) add(out, a, Kind.OBJECT);
        else if (op.equals("instance-of") || op.equals("array-length")) add(out, b, Kind.OBJECT);
        else if (op.equals("new-array")) add(out, b, Kind.WORD);
        else if (op.endsWith("-switch")) add(out, a, Kind.WORD);
        else if (op.equals("if-eqz") || op.equals("if-nez")) add(out, a, Kind.WORD_OR_OBJECT);
        else if (op.equals("if-eq") || op.equals("if-ne")) {
            add(out, a, Kind.WORD_OR_OBJECT);
            add(out, b, Kind.WORD_OR_OBJECT);
        } else if (op.startsWith("if-") && op.endsWith("z")) add(out, a, Kind.WORD);
        else if (op.startsWith("if-")) {
            add(out, a, Kind.WORD);
            add(out, b, Kind.WORD);
        } else if (op.startsWith("aget")) {
            add(out, b, Kind.OBJECT);
            add(out, c, Kind.WORD);
        } else if (op.startsWith("aput")) {
            add(out, a, stored(op));
            add(out, b, Kind.OBJECT);
            add(out, c, Kind.WORD);
        } else if (op.startsWith("iget")) add(out, b, Kind.OBJECT);
        else if (op.startsWith("iput")) {
            add(out, a, stored(op));
            add(out, b, Kind.OBJECT);
        } else if (op.startsWith("sput")) add(out, a, stored(op));
        else arithmetic(op, a, b, c, out);
        return out;
    }

    /** cmp-long, neg-int, long-to-int, add-double, shl-long/2addr, add-int/lit8 and the like. */
    private static void arithmetic(String op, int a, int b, int c, List<Read> out) {
        String base = op.contains("/") ? op.substring(0, op.indexOf('/')) : op;
        Kind kind = base.contains("-to-") ? kindOf(base.substring(0, base.indexOf("-to-")))
            : kindOf(base.substring(base.indexOf('-') + 1));
        if (kind == null) return;
        // A long is shifted by an int.
        Kind second = base.equals("shl-long") || base.equals("shr-long") || base.equals("ushr-long") ? Kind.WORD : kind;
        if (op.endsWith("/2addr")) {
            add(out, a, kind);
            add(out, b, second);
        } else {
            add(out, b, kind);
            add(out, c, second);
        }
    }

    private static Kind kindOf(String type) {
        if (type.startsWith("long") || type.startsWith("double")) return Kind.WIDE;
        if (type.startsWith("int") || type.startsWith("float")) return Kind.WORD;
        return null;
    }

    private static Kind stored(String op) {
        return op.contains("-wide") ? Kind.WIDE : op.contains("-object") ? Kind.OBJECT : Kind.WORD;
    }

    private static void add(List<Read> out, int register, Kind kind) {
        if (register >= 0) out.add(new Read(register, kind));
    }

    private static void call(Instruction i, String op, List<Read> out) {
        int[] registers;
        if (i instanceof RegisterRangeInstruction r) {
            registers = new int[r.getRegisterCount()];
            for (int k = 0; k < registers.length; k++) registers[k] = r.getStartRegister() + k;
        } else if (i instanceof FiveRegisterInstruction r) {
            int[] all = {r.getRegisterC(), r.getRegisterD(), r.getRegisterE(), r.getRegisterF(), r.getRegisterG()};
            registers = java.util.Arrays.copyOf(all, r.getRegisterCount());
        } else {
            return;
        }
        if (!(((ReferenceInstruction) i).getReference() instanceof MethodReference target)) return;
        if (op.startsWith("invoke-polymorphic") || op.startsWith("invoke-custom")) return;
        int k = 0;
        if (!op.startsWith("invoke-static")) out.add(new Read(registers[k++], Kind.OBJECT));
        for (CharSequence type : target.getParameterTypes()) {
            char first = type.charAt(0);
            Kind kind = first == 'J' || first == 'D' ? Kind.WIDE : first == 'L' || first == '[' ? Kind.OBJECT : Kind.WORD;
            out.add(new Read(registers[k], kind));
            k += kind == Kind.WIDE ? 2 : 1;
        }
    }

    /** Puts the readable names back, using R8's mapping file. */
    private static class Names {
        private final Map<String, String> classes = new HashMap<>();
        private final Map<String, String> functions = new HashMap<>();

        Names(Path mapping) throws Exception {
            if (mapping == null || !Files.exists(mapping)) return;
            String current = null;
            for (String line : Files.readAllLines(mapping)) {
                if (line.isEmpty() || line.trim().startsWith("#")) continue;
                int arrow = line.lastIndexOf(" -> ");
                if (arrow < 0) continue;
                if (!line.startsWith(" ")) {
                    current = line.substring(arrow + 4, line.length() - 1);
                    classes.put(current, line.substring(0, arrow));
                } else if (line.contains("(")) {
                    String original = line.substring(0, line.indexOf('(')).trim();
                    original = original.substring(original.lastIndexOf(' ') + 1);
                    // Inlined functions come first; the last line of a group is the function itself.
                    functions.put(current + "." + line.substring(arrow + 4), original);
                }
            }
        }

        String of(Method m) {
            String type = m.getDefiningClass();
            String shortType = type.substring(1, type.length() - 1).replace('/', '.');
            String readable = classes.getOrDefault(shortType, shortType);
            String function = functions.getOrDefault(shortType + "." + m.getName(), m.getName());
            return function.contains(".") ? function + "  (" + shortType + "." + m.getName() + ")"
                : readable + "." + function + "  (" + shortType + "." + m.getName() + ")";
        }
    }
}
