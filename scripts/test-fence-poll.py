#!/usr/bin/env python3
"""Verify actual GlFence status handling without a GL context."""
import pathlib
import subprocess
import sys
import tempfile

source=pathlib.Path(sys.argv[1]).resolve(strict=True)
base="org.embeddedt.embeddium.impl."
with tempfile.TemporaryDirectory() as tmp:
    root=pathlib.Path(tmp)
    def write(pkg,name,body):
        path=root/pkg.replace(".","/")/(name+".java")
        path.parent.mkdir(parents=True,exist_ok=True)
        path.write_text("package "+pkg+";\n"+body,encoding="utf-8")
    write("org.taumc.celeritas.lwjgl","GL32","""
public class GL32 {
    public static final int GL_SYNC_STATUS=0x9114, GL_SIGNALED=0x9119, GL_UNSIGNALED=0x9118,
        GL_ALREADY_SIGNALED=0x911A, GL_TIMEOUT_EXPIRED=0x911B, GL_CONDITION_SATISFIED=0x911C, GL_WAIT_FAILED=0x911D;
}
""")
    write("org.taumc.celeritas.lwjgl","MemoryStack","""
import java.nio.IntBuffer;
public class MemoryStack implements AutoCloseable {
    public static int pushes,closes;
    public static MemoryStack stackPush(){pushes++;return new MemoryStack();}
    public IntBuffer callocInt(int size){return IntBuffer.allocate(size);}
    public void close(){closes++;}
}
""")
    write("org.taumc.celeritas.lwjgl","LWJGLServiceProvider","""
import java.nio.IntBuffer;
public class LWJGLServiceProvider {
    public static final Fake LWJGL=new Fake();
    public static class Fake {
        public int status, length=1, clientCalls, queryCalls, deletes;
        public int glClientWaitSync(long id,int flags,long timeout){
            if(id!=123 || flags!=0 || timeout!=0)throw new AssertionError("not a nonblocking poll");
            clientCalls++;return status;
        }
        public int glGetSynci(long id,int pname,IntBuffer count){
            if(id!=123||pname!=GL32.GL_SYNC_STATUS)throw new AssertionError();
            queryCalls++;count.put(0,length);return status;
        }
        public void glDeleteSync(long id){if(id!=123)throw new AssertionError();deletes++;}
    }
}
""")
    write(base+"gl.sync","FenceProbe","""
import org.taumc.celeritas.lwjgl.*;
import static org.taumc.celeritas.lwjgl.GL32.*;
import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;
public class FenceProbe {
    static void check(boolean b){if(!b)throw new AssertionError();}
    static void fails(Runnable action){try{action.run();throw new AssertionError("expected failure");}catch(RuntimeException expected){}}
    public static void main(String[] args){
        boolean client=Boolean.getBoolean("gg2.celeritas.clientFencePoll");
        var fence=new GlFence(123);
        for(int i=0;i<1000;i++){
            LWJGL.status=client?GL_TIMEOUT_EXPIRED:GL_UNSIGNALED;
            check(!fence.isCompleted());
            LWJGL.status=client?GL_ALREADY_SIGNALED:GL_SIGNALED;
            check(fence.isCompleted());
        }
        if(client){
            LWJGL.status=GL_CONDITION_SATISFIED;check(fence.isCompleted());
            LWJGL.status=GL_WAIT_FAILED;fails(fence::isCompleted);
            LWJGL.status=0;fails(fence::isCompleted);
            check(LWJGL.clientCalls==2003&&LWJGL.queryCalls==0&&MemoryStack.pushes==0);
        }else{
            LWJGL.length=0;fails(fence::isCompleted);
            check(LWJGL.queryCalls==2001&&LWJGL.clientCalls==0&&MemoryStack.pushes==MemoryStack.closes);
        }
        fence.delete();
        fails(fence::isCompleted);
        check(LWJGL.deletes==1);
        System.out.println("Fence polling status/lifecycle probe passed: client="+client);
    }
}
""")
    actual=source/"common/src/main/java"/base.replace(".","/")/"gl/sync/GlFence.java"
    classes=root/"classes"
    classes.mkdir()
    subprocess.run(["javac","-d",str(classes),*map(str,root.rglob("*.java")),str(actual)],check=True)
    for flags in [[],["-Dgg2.celeritas.clientFencePoll=true"]]:
        subprocess.run(["java",*flags,"-cp",str(classes),base+"gl.sync.FenceProbe"],check=True)
