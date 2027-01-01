// SyncVPN: makes ics-openvpn's status notification go through SyncVpnNotificationHook, so that OpenVPN shows the
// app's single notification instead of a second one. Run again after replacing openvpn-ics.aar (needs asm on -cp):
//   java -cp asm-9.1.jar PatchOpenVpnNotification.java OpenVPNService.class
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public class PatchOpenVpnNotification {
    private static final String HOOK = "de/blinkt/openvpn/core/SyncVpnNotificationHook";

    public static void main(String[] args) throws Exception {
        Path file = Paths.get(args[0]);
        ClassReader reader = new ClassReader(Files.readAllBytes(file));
        ClassWriter writer = new ClassWriter(reader, 0);
        int[] patched = {0};
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] ex) {
                MethodVisitor next = super.visitMethod(access, name, desc, signature, ex);
                if (!name.equals("showNotification")) return next;
                return new MethodVisitor(Opcodes.ASM9, next) {
                    @Override
                    public void visitMethodInsn(int op, String owner, String method, String mDesc, boolean itf) {
                        if (mDesc.equals("(ILandroid/app/Notification;)V") && method.equals("startForeground")) {
                            patched[0]++;
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOK, method,
                                "(Landroid/app/Service;ILandroid/app/Notification;)V", false);
                        } else if (mDesc.equals("(ILandroid/app/Notification;)V") && method.equals("notify")) {
                            patched[0]++;
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOK, method,
                                "(Landroid/app/NotificationManager;ILandroid/app/Notification;)V", false);
                        } else {
                            super.visitMethodInsn(op, owner, method, mDesc, itf);
                        }
                    }
                };
            }
        }, 0);
        if (patched[0] != 2) throw new IllegalStateException("Expected 2 calls to patch, found " + patched[0]);
        Files.write(file, writer.toByteArray());
        System.out.println("Patched " + patched[0] + " calls");
    }
}
