package com.owenperry.capstone.common;

import com.esotericsoftware.kryo.Kryo;
import com.esotericsoftware.kryonet.EndPoint;

/**
 * Shared Networking Configuration.
 * Both client and server must register the same classes in the same order.
 */
public class Network {

    public static void register(EndPoint endPoint) {
        Kryo kryo = endPoint.getKryo();
        
        // Register standard Java types often used in packets
        kryo.register(java.util.ArrayList.class);
        kryo.register(java.util.HashMap.class);
        kryo.register(java.util.HashSet.class);

        // Register packets
        kryo.register(JoinSession.class);
        kryo.register(ObjectUpdate.class);
        kryo.register(ObjectCreation.class);
        kryo.register(ObjectDeletion.class);
        kryo.register(ObjectColorUpdate.class);
        kryo.register(ObjectLabelUpdate.class);
        kryo.register(FullState.class);
        kryo.register(SessionList.class);
        kryo.register(SessionAction.class);
        kryo.register(SessionAction.ActionType.class);
        kryo.register(BackupList.class);
    }

    // --- Packet Definitions ---

    public static class JoinSession {
        public String userName;
        public String sessionId;
    }

    public static class ObjectUpdate {
        public String objectId;
        public float x, y, z;
        public float rotX, rotY, rotZ, rotW;
        public float scale = 1.0f;
    }

    public static class ObjectCreation {
        public String objectId;
        public String modelPath; // e.g., "Models/Teapot.obj" or a local path
        public String label; // Friendly name
        public float x, y, z;
        public float rotX, rotY, rotZ, rotW;
        public float scale = 1.0f;
        public float r = 1, g = 1, b = 1, a = 1; // Color
    }

    public static class ObjectDeletion {
        public String objectId;
    }

    public static class ObjectColorUpdate {
        public String objectId;
        public float r, g, b, a;
    }

    public static class ObjectLabelUpdate {
        public String objectId;
        public String label;
    }

    public static class FullState {
        public java.util.ArrayList<ObjectCreation> objects;
    }

    public static class SessionList {
        public java.util.ArrayList<String> sessionNames;
    }

    public static class SessionAction {
        public enum ActionType { CREATE, LOCK, DELETE, SHARE, BACKUP, RESTORE }
        public ActionType type;
        public String sessionId;
        public String targetUser; // For SHARE action
        public String backupId;   // For RESTORE action
    }

    public static class BackupList {
        public java.util.ArrayList<String> backupNames;
    }
}
