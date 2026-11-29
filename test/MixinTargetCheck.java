import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

// Checks every injector in classes/ against the mod jars it targets: the target class exists, each `method` selector
// names a method of it, and each INVOKE / FIELD / NEW @At target occurs in that method. Run after updating mods:
// a mod update that renames or rewrites a hooked method makes the injection silently miss (compat mixins don't require).
// Vanilla targets are skipped (the Minecraft jar doesn't change); mod classes are read from mods/ including nested jars.
// A selector or @At is fine if any of a multi-target mixin's targets has it. Extra jars (e.g. the Roxy-patched Voxy) are
// read before mods/, so they win over the unpatched copies nested in mod jars.
// usage: java -cp "classes;asm;asm-tree" test/MixinTargetCheck.java <mods dir> [extra jar...]
public class MixinTargetCheck {
    static final Map<String, byte[]> MOD_CLASSES = new HashMap<>();
    static final List<String> INJECTORS = List.of("Inject", "WrapOperation", "WrapMethod", "ModifyExpressionValue",
        "ModifyReturnValue", "Redirect", "ModifyArg", "ModifyArgs", "ModifyVariable", "ModifyConstant", "WrapWithCondition");

    public static void main(String[] args) throws IOException {
        for (int i = 1; i < args.length; i++) index(Files.newInputStream(Path.of(args[i])));
        try (var jars = Files.list(Path.of(args[0]))) {
            for (Path jar : jars.filter(p -> p.toString().endsWith(".jar")).toList()) index(Files.newInputStream(jar));
        }
        List<String> problems = new ArrayList<>();
        int checked = 0;
        try (var files = Files.walk(Path.of("classes"))) {
            for (Path file : files.filter(p -> p.toString().endsWith(".class")).toList()) {
                ClassNode mixin = read(Files.readAllBytes(file));
                AnnotationNode at = annotation(mixin.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Mixin;");
                if (at == null) continue;
                List<ClassNode> classes = new ArrayList<>();
                for (String target : targets(at)) {
                    byte[] bytes = MOD_CLASSES.get(target);
                    if (bytes != null) classes.add(read(bytes));
                    else if (!target.startsWith("net/minecraft/") && !target.startsWith("com/mojang/")) problems.add(mixin.name + ": target class not in any mod jar: " + target);
                }
                if (!classes.isEmpty()) for (MethodNode handler : mixin.methods) checked += check(mixin.name, handler, classes, problems);
            }
        }
        problems.forEach(p -> System.out.println("MISS " + p));
        System.out.println("MixinTargetCheck: " + checked + " injectors checked against mod jars, " + problems.size() + " problems");
        if (!problems.isEmpty()) System.exit(1);
    }

    static int check(String mixin, MethodNode handler, List<ClassNode> classes, List<String> problems) {
        int n = 0;
        for (List<AnnotationNode> list : List.of(nn(handler.visibleAnnotations), nn(handler.invisibleAnnotations))) {
            for (AnnotationNode a : list) {
                String simple = a.desc.substring(a.desc.lastIndexOf('/') + 1, a.desc.length() - 1);
                if (!INJECTORS.contains(simple)) continue;
                n++;
                List<MethodNode> methods = new ArrayList<>();
                for (Object sel : list(value(a, "method"))) {
                    List<MethodNode> found = new ArrayList<>();
                    for (ClassNode cls : classes) found.addAll(find(cls, (String) sel));
                    if (found.isEmpty()) problems.add(mixin + "." + handler.name + ": no method '" + sel + "' in " + classes.get(0).name);
                    methods.addAll(found);
                }
                for (Object o : list(value(a, "at"))) checkAt(mixin, handler, (AnnotationNode) o, methods, problems);
                Object single = value(a, "at");
                if (single instanceof AnnotationNode an) checkAt(mixin, handler, an, methods, problems);
            }
        }
        return n;
    }

    static void checkAt(String mixin, MethodNode handler, AnnotationNode at, List<MethodNode> methods, List<String> problems) {
        String kind = (String) value(at, "value");
        String target = (String) value(at, "target");
        if (target == null || methods.isEmpty() || !(kind.equals("INVOKE") || kind.equals("FIELD") || kind.equals("NEW"))) return;
        for (MethodNode m : methods) {
            for (AbstractInsnNode insn : m.instructions) {
                if (insn instanceof MethodInsnNode mi && kind.equals("INVOKE") && target.equals("L" + mi.owner + ";" + mi.name + mi.desc)) return;
                if (insn instanceof FieldInsnNode fi && kind.equals("FIELD") && target.equals("L" + fi.owner + ";" + fi.name + ":" + fi.desc)) return;
                if (insn instanceof TypeInsnNode ti && kind.equals("NEW") && (target.equals(ti.desc) || target.equals("L" + ti.desc + ";"))) return;
            }
        }
        problems.add(mixin + "." + handler.name + ": @At(" + kind + ") '" + target + "' not found in " + methods.get(0).name);
    }

    static List<MethodNode> find(ClassNode cls, String selector) {
        String name = selector, desc = null;
        int paren = selector.indexOf('(');
        if (paren >= 0) { name = selector.substring(0, paren); desc = selector.substring(paren); }
        List<MethodNode> out = new ArrayList<>();
        for (MethodNode m : cls.methods) if (m.name.equals(name) && (desc == null || desc.equals(m.desc))) out.add(m);
        return out;
    }

    static List<String> targets(AnnotationNode mixin) {
        List<String> out = new ArrayList<>();
        for (Object o : list(value(mixin, "value"))) out.add(((Type) o).getInternalName());
        for (Object o : list(value(mixin, "targets"))) out.add(((String) o).replace('.', '/'));
        return out;
    }

    static void index(InputStream in) throws IOException {
        try (ZipInputStream zip = new ZipInputStream(in)) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                if (e.getName().endsWith(".class")) MOD_CLASSES.putIfAbsent(e.getName().substring(0, e.getName().length() - 6), zip.readAllBytes());
                else if (e.getName().endsWith(".jar")) index(new ByteArrayInputStream(zip.readAllBytes()));
            }
        }
    }

    static ClassNode read(byte[] bytes) { ClassNode c = new ClassNode(); new ClassReader(bytes).accept(c, 0); return c; }
    static AnnotationNode annotation(List<AnnotationNode> list, String desc) { for (AnnotationNode a : nn(list)) if (a.desc.equals(desc)) return a; return null; }
    static Object value(AnnotationNode a, String key) { if (a.values != null) for (int i = 0; i < a.values.size(); i += 2) if (a.values.get(i).equals(key)) return a.values.get(i + 1); return null; }
    static List<?> list(Object o) { return o instanceof List<?> l ? l : List.of(); }
    static <T> List<T> nn(List<T> l) { return l == null ? List.of() : l; }
}
