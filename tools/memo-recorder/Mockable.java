import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;

/** Default-return SDK for unit tests. Only the dispatch JVM layers four Android overrides on top. */
public class Mockable {
    public static void main(String[] a) throws Exception {
        boolean dispatch = a.length == 3;
        try (ZipFile in = new ZipFile(a[0]); ZipOutputStream out = new ZipOutputStream(new FileOutputStream(a[1]))) {
            for (ZipEntry e : Collections.list(in.entries())) {
                String n = e.getName();
                if (!n.endsWith(".class") || n.startsWith("java/") || n.startsWith("org/json/") || n.startsWith("junit/")) continue;
                if (dispatch && !Set.of("android/content/Context.class", "android/app/Service.class",
                        "android/os/Environment.class", "android/text/TextUtils.class").contains(n)) continue;
                ClassReader r = new ClassReader(in.getInputStream(e).readAllBytes());
                ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
                r.accept(new ClassVisitor(Opcodes.ASM9, w) {
                    public MethodVisitor visitMethod(int acc, String name, String desc, String sig, String[] ex) {
                        MethodVisitor m = super.visitMethod(acc & ~Opcodes.ACC_NATIVE, name, desc, sig, ex);
                        if ((acc & Opcodes.ACC_ABSTRACT) != 0) return m;
                        String sup = r.getSuperName();
                        m.visitCode();
                        if (dispatch && n.equals("android/content/Context.class") && name.equals("getString")
                                && desc.equals("(I)Ljava/lang/String;")) {
                            m.visitVarInsn(Opcodes.ILOAD, 1);
                            return forward(m, "app/buddy/assistant/MemoRecorderDispatchTest", name, desc);
                        }
                        if (dispatch && name.equals("getDataDirectory"))
                            return forward(m, "app/buddy/assistant/MemoRecorderDispatchTest", name, desc);
                        if (dispatch && name.equals("join") && desc.contains("Iterable")) {
                            m.visitVarInsn(Opcodes.ALOAD, 0);
                            m.visitVarInsn(Opcodes.ALOAD, 1);
                            return forward(m, "java/lang/String", name, desc);
                        }
                        if (name.equals("<init>")) {
                            m.visitVarInsn(Opcodes.ALOAD, 0);
                            if (dispatch && sup.equals("android/content/ContextWrapper")) {
                                m.visitInsn(Opcodes.ACONST_NULL);
                                m.visitMethodInsn(Opcodes.INVOKESPECIAL, sup, "<init>", "(Landroid/content/Context;)V", false);
                            } else m.visitMethodInsn(Opcodes.INVOKESPECIAL, sup, "<init>", "()V", false);
                        }
                        Type t = Type.getReturnType(desc);
                        switch (t.getSort()) {
                            case Type.VOID: m.visitInsn(Opcodes.RETURN); break;
                            case Type.LONG: m.visitInsn(Opcodes.LCONST_0); m.visitInsn(Opcodes.LRETURN); break;
                            case Type.FLOAT: m.visitInsn(Opcodes.FCONST_0); m.visitInsn(Opcodes.FRETURN); break;
                            case Type.DOUBLE: m.visitInsn(Opcodes.DCONST_0); m.visitInsn(Opcodes.DRETURN); break;
                            case Type.ARRAY: case Type.OBJECT: m.visitInsn(Opcodes.ACONST_NULL); m.visitInsn(Opcodes.ARETURN); break;
                            default: m.visitInsn(Opcodes.ICONST_0); m.visitInsn(Opcodes.IRETURN);
                        }
                        m.visitMaxs(0, 0);
                        m.visitEnd();
                        return null;
                    }
                }, 0);
                out.putNextEntry(new ZipEntry(n));
                out.write(w.toByteArray());
            }
        }
    }

    private static MethodVisitor forward(MethodVisitor m, String owner, String name, String desc) {
        m.visitMethodInsn(Opcodes.INVOKESTATIC, owner, name, desc, false);
        m.visitInsn(Opcodes.ARETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        return null;
    }
}
