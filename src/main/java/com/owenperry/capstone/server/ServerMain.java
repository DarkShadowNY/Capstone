package com.owenperry.capstone.server;

import com.esotericsoftware.kryonet.Connection;
import com.esotericsoftware.kryonet.Listener;
import com.esotericsoftware.kryonet.Server;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.owenperry.capstone.common.Network;

import java.io.*;
import java.util.*;

/**
 * Headless Server Application.
 * Manages sessions and synchronizes object states between clients.
 */
public class ServerMain {

    private Server server;
    private static final int TCP_PORT = 54555;
    private static final int UDP_PORT = 54777;

    private Map<String, Session> sessions = new HashMap<>();
    private Map<Integer, String> connectionSessionMap = new HashMap<>();
    private Map<Integer, String> connectionUserMap = new HashMap<>();
    private Gson gson = new Gson();
    private final String SAVE_FILE = "sessions.json";

    public static void main(String[] args) {
        new ServerMain().start();
    }

    public void start() {
        loadSessions();
        server = new Server();
        Network.register(server);

        server.addListener(new Listener() {
            @Override
            public void connected(Connection connection) {
                System.out.println("Client connected: " + connection.getRemoteAddressTCP());
            }

            @Override
            public void disconnected(Connection connection) {
                System.out.println("Client disconnected.");
                connectionSessionMap.remove(connection.getID());
                connectionUserMap.remove(connection.getID());
            }

            @Override
            public void received(Connection connection, Object object) {
                if (object instanceof Network.JoinSession) {
                    handleJoinSession(connection, (Network.JoinSession) object);
                } else if (object instanceof Network.ObjectUpdate) {
                    handleObjectUpdate(connection, (Network.ObjectUpdate) object);
                } else if (object instanceof Network.ObjectCreation) {
                    handleObjectCreation(connection, (Network.ObjectCreation) object);
                } else if (object instanceof Network.ObjectDeletion) {
                    handleObjectDeletion(connection, (Network.ObjectDeletion) object);
                } else if (object instanceof Network.ObjectColorUpdate) {
                    handleObjectColorUpdate(connection, (Network.ObjectColorUpdate) object);
                } else if (object instanceof Network.ObjectLabelUpdate) {
                    handleObjectLabelUpdate(connection, (Network.ObjectLabelUpdate) object);
                } else if (object instanceof Network.SessionAction) {
                    handleSessionAction(connection, (Network.SessionAction) object);
                }
            }
        });

        try {
            server.bind(TCP_PORT, UDP_PORT);
            server.start();
            System.out.println("Server started on TCP:" + TCP_PORT + " UDP:" + UDP_PORT);
        } catch (IOException e) {
            System.err.println("Failed to start server: " + e.getMessage());
        }
    }

    private void handleJoinSession(Connection connection, Network.JoinSession join) {
        System.out.println("User " + join.userName + " joining session: " + join.sessionId);
        
        connectionUserMap.put(connection.getID(), join.userName);
        
        Session session = sessions.get(join.sessionId);
        if (session == null) {
            session = new Session(join.sessionId, join.userName);
            // If it's a default user session, make sure it's not global "System" session
            // and only visible to the creator by default.
            sessions.put(join.sessionId, session);
            saveSessions();
        }

        // Defensive check for null collections (e.g., if loaded from old JSON)
        if (session.sharedWith == null) session.sharedWith = new HashSet<>();
        if (session.objects == null) session.objects = new HashMap<>();

        // Check if user has access to this session
        if (!session.creator.equals(join.userName) && !session.sharedWith.contains(join.userName) && !session.creator.equals("System")) {
            System.out.println("Access denied for " + join.userName + " to session " + join.sessionId);
            // Optionally send an error packet, but for now we just don't join
            sendSessionList(connection, join.userName);
            return;
        }

        connectionSessionMap.put(connection.getID(), join.sessionId);

        // Send current state to the joining user
        Network.FullState state = new Network.FullState();
        state.objects = new ArrayList<>(session.objects.values());
        connection.sendTCP(state);
        
        // Send backup list
        sendBackupList(connection, session);
        
        // Also send updated session list (might have been created)
        sendSessionList(connection, join.userName);
    }

    private void handleObjectUpdate(Connection connection, Network.ObjectUpdate update) {
        String sessionId = connectionSessionMap.get(connection.getID());
        if (sessionId == null) return;

        Session session = sessions.get(sessionId);
        if (session != null && !session.isLocked) {
            // Defensive check
            if (session.objects == null) session.objects = new HashMap<>();

            Network.ObjectCreation obj = session.objects.get(update.objectId);
            if (obj != null) {
                obj.x = update.x;
                obj.y = update.y;
                obj.z = update.z;
                // Store rotation and scale in ObjectCreation for persistence
                obj.rotX = update.rotX;
                obj.rotY = update.rotY;
                obj.rotZ = update.rotZ;
                obj.rotW = update.rotW;
                obj.scale = update.scale;
                
                // Broadcast update to all other clients in the same session
                broadcastToSession(connection, update, sessionId);
                saveSessions();
            }
        }
    }

    private void handleObjectCreation(Connection connection, Network.ObjectCreation creation) {
        String sessionId = connectionSessionMap.get(connection.getID());
        if (sessionId == null) return;

        Session session = sessions.get(sessionId);
        if (session != null && !session.isLocked) {
            if (session.objects == null) session.objects = new HashMap<>();
            session.objects.put(creation.objectId, creation);
            broadcastToSession(null, creation, sessionId);
            saveSessions();
        }
    }

    private void handleObjectDeletion(Connection connection, Network.ObjectDeletion deletion) {
        String sessionId = connectionSessionMap.get(connection.getID());
        if (sessionId == null) return;

        Session session = sessions.get(sessionId);
        if (session != null && !session.isLocked) {
            if (session.objects == null) session.objects = new HashMap<>();
            session.objects.remove(deletion.objectId);
            broadcastToSession(null, deletion, sessionId);
            saveSessions();
        }
    }

    private void handleObjectColorUpdate(Connection connection, Network.ObjectColorUpdate update) {
        String sessionId = connectionSessionMap.get(connection.getID());
        if (sessionId == null) return;

        Session session = sessions.get(sessionId);
        if (session != null && !session.isLocked) {
            if (session.objects == null) session.objects = new HashMap<>();
            Network.ObjectCreation obj = session.objects.get(update.objectId);
            if (obj != null) {
                obj.r = update.r;
                obj.g = update.g;
                obj.b = update.b;
                obj.a = update.a;
                broadcastToSession(connection, update, sessionId);
                saveSessions();
            }
        }
    }

    private void handleObjectLabelUpdate(Connection connection, Network.ObjectLabelUpdate update) {
        String sessionId = connectionSessionMap.get(connection.getID());
        if (sessionId == null) return;

        Session session = sessions.get(sessionId);
        if (session != null && !session.isLocked) {
            if (session.objects == null) session.objects = new HashMap<>();
            Network.ObjectCreation obj = session.objects.get(update.objectId);
            if (obj != null) {
                obj.label = update.label;
                broadcastToSession(connection, update, sessionId);
                saveSessions();
            }
        }
    }

    private void handleSessionAction(Connection connection, Network.SessionAction action) {
        String userName = connectionUserMap.get(connection.getID());
        if (userName == null) return;

        Session session = sessions.get(action.sessionId);
        
        if (session != null) {
            // Only creator can lock, delete, or share
            if (!session.creator.equals(userName)) {
                System.out.println("User " + userName + " unauthorized for action " + action.type + " on " + action.sessionId);
                return;
            }

            if (action.type == Network.SessionAction.ActionType.LOCK) {
                session.isLocked = !session.isLocked;
            } else if (action.type == Network.SessionAction.ActionType.DELETE) {
                sessions.remove(action.sessionId);
            } else if (action.type == Network.SessionAction.ActionType.SHARE) {
                if (action.targetUser != null && !action.targetUser.isEmpty()) {
                    if (session.sharedWith == null) session.sharedWith = new HashSet<>();
                    session.sharedWith.add(action.targetUser);
                    System.out.println("Session " + action.sessionId + " shared with " + action.targetUser);
                }
            } else if (action.type == Network.SessionAction.ActionType.BACKUP) {
                String timestamp = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date());
                String backupId = session.id + " - " + timestamp;
                
                // Deep copy objects
                Map<String, Network.ObjectCreation> backupObjects = new HashMap<>();
                for (Map.Entry<String, Network.ObjectCreation> entry : session.objects.entrySet()) {
                    String json = gson.toJson(entry.getValue());
                    backupObjects.put(entry.getKey(), gson.fromJson(json, Network.ObjectCreation.class));
                }
                
                if (session.backups == null) session.backups = new HashMap<>();
                session.backups.put(backupId, backupObjects);
                System.out.println("Backup created for session " + session.id + ": " + backupId);
                sendBackupList(null, session); // Broadcast to all in session
            } else if (action.type == Network.SessionAction.ActionType.RESTORE) {
                if (action.backupId != null && session.backups != null && session.backups.containsKey(action.backupId)) {
                    Map<String, Network.ObjectCreation> backupObjects = session.backups.get(action.backupId);
                    
                    // Deep copy back to session
                    session.objects.clear();
                    for (Map.Entry<String, Network.ObjectCreation> entry : backupObjects.entrySet()) {
                        String json = gson.toJson(entry.getValue());
                        session.objects.put(entry.getKey(), gson.fromJson(json, Network.ObjectCreation.class));
                    }
                    
                    System.out.println("Session " + session.id + " restored from backup: " + action.backupId);
                    
                    // Broadcast full state to all in session
                    Network.FullState state = new Network.FullState();
                    state.objects = new ArrayList<>(session.objects.values());
                    broadcastToSession(null, state, session.id);
                }
            }
            saveSessions();
            
            // Broadcast new session list to all relevant users
            broadcastSessionLists();
        }
    }

    private void sendSessionList(Connection connection, String userName) {
        Network.SessionList list = new Network.SessionList();
        list.sessionNames = new ArrayList<>();
        for (Session s : sessions.values()) {
            if (s.sharedWith == null) s.sharedWith = new HashSet<>();
            if (s.creator.equals(userName) || s.sharedWith.contains(userName) || s.creator.equals("System")) {
                list.sessionNames.add(s.id);
            }
        }
        connection.sendTCP(list);
    }

    private void sendBackupList(Connection connection, Session session) {
        Network.BackupList list = new Network.BackupList();
        list.backupNames = new ArrayList<>(session.backups.keySet());
        if (connection != null) {
            connection.sendTCP(list);
        } else {
            broadcastToSession(null, list, session.id);
        }
    }

    private void broadcastSessionLists() {
        for (Connection conn : server.getConnections()) {
            String uName = connectionUserMap.get(conn.getID());
            if (uName != null) {
                sendSessionList(conn, uName);
            }
        }
    }

    private void broadcastToSession(Connection exclude, Object packet, String sessionId) {
        for (Connection conn : server.getConnections()) {
            if (conn != exclude && sessionId.equals(connectionSessionMap.get(conn.getID()))) {
                conn.sendTCP(packet);
            }
        }
    }

    private void saveSessions() {
        try (Writer writer = new FileWriter(SAVE_FILE)) {
            gson.toJson(sessions, writer);
        } catch (IOException e) {
            System.err.println("Error saving sessions: " + e.getMessage());
        }
    }

    private void loadSessions() {
        File file = new File(SAVE_FILE);
        if (!file.exists()) {
            // Default session
            sessions.put("DefaultSession", new Session("DefaultSession", "System"));
            return;
        }
        try (Reader reader = new FileReader(file)) {
            java.lang.reflect.Type type = new TypeToken<Map<String, Session>>() {}.getType();
            sessions = gson.fromJson(reader, type);
            if (sessions == null) {
                sessions = new HashMap<>();
            } else {
                // Ensure all loaded sessions have initialized collections
                for (Session s : sessions.values()) {
                    if (s.sharedWith == null) s.sharedWith = new HashSet<>();
                    if (s.objects == null) s.objects = new HashMap<>();
                    if (s.backups == null) s.backups = new HashMap<>();
                }
            }
        } catch (IOException e) {
            System.err.println("Error loading sessions: " + e.getMessage());
        }
    }

    private static class Session {
        public String id;
        public String creator;
        public boolean isLocked = false;
        public Set<String> sharedWith = new HashSet<>();
        public Map<String, Network.ObjectCreation> objects = new HashMap<>();
        public Map<String, Map<String, Network.ObjectCreation>> backups = new HashMap<>();

        public Session(String id, String creator) {
            this.id = id;
            this.creator = creator;
        }
    }
}
