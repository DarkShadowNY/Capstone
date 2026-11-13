package com.owenperry.capstone.client;

import com.jme3.app.SimpleApplication;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.collision.CollisionResult;
import com.jme3.collision.CollisionResults;
import com.jme3.font.BitmapText;
import com.jme3.font.Rectangle;
import com.jme3.input.KeyInput;
import com.jme3.input.MouseInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.input.controls.MouseButtonTrigger;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Quaternion;
import com.jme3.math.Ray;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.material.RenderState;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.system.AppSettings;
import com.owenperry.capstone.common.Network;
import com.esotericsoftware.kryonet.Client;
import com.esotericsoftware.kryonet.Connection;
import com.esotericsoftware.kryonet.Listener;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Main Client Application for the 3D Collaboration Workspace.
 * This class handles the 3D rendering and user interface.
 */
public class ClientMain extends SimpleApplication {

    private Client client;
    private final String SERVER_IP = "localhost";
    private final int TCP_PORT = 54555;
    private final int UDP_PORT = 54777;

    private String userName;
    private String currentSessionId = "DefaultSession";
    private Map<String, Spatial> sessionObjects = new HashMap<>();
    private Spatial selectedObject;
    private Node modelsNode;
    private java.util.List<String> availableSessions = new java.util.ArrayList<>();
    private java.util.List<String> availableBackups = new java.util.ArrayList<>();
    private BitmapText fpsText;
    private BitmapText hotkeyText;
    private BitmapText selectedObjectNameText;
    private Map<String, Spatial> outlines = new HashMap<>();

    public static void main(String[] args) {
        // Use system look and feel for file choosers
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); } catch (Exception ignored) {}
        
        ClientMain app = new ClientMain();
        AppSettings settings = new AppSettings(true);
        settings.setTitle("Multi-User 3D Collaboration");
        app.setSettings(settings);
        app.setPauseOnLostFocus(false);
        app.start();
    }

    @Override
    public void simpleInitApp() {
        // Disable default stats
        setDisplayFps(false);
        setDisplayStatView(false);

        // 1. Setup Scene
        viewPort.setBackgroundColor(ColorRGBA.DarkGray);
        modelsNode = new Node("ModelsNode");
        rootNode.attachChild(modelsNode);

        // 2. Add Basic Lighting
        DirectionalLight sun = new DirectionalLight();
        sun.setDirection(new Vector3f(-0.5f, -0.5f, -0.5f).normalizeLocal());
        sun.setColor(ColorRGBA.White);
        rootNode.addLight(sun);

        // 3. Setup Camera
        flyCam.setMoveSpeed(20f);
        cam.setLocation(new Vector3f(0, 5, 15));
        cam.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        
        initNetworking();
        initInput();
        initGui();

        // 5. Register Custom STL Loader
        assetManager.registerLoader(STLLoader.class, "stl");
        
        // Add FileLocator to allow loading from absolute paths
        assetManager.registerLocator("/", FileLocator.class);
        
        // Also register root drives for Windows absolute paths
        for (File root : File.listRoots()) {
            assetManager.registerLocator(root.getAbsolutePath(), FileLocator.class);
        }

        // Prompt for username
        SwingUtilities.invokeLater(() -> {
            JFrame parent = new JFrame();
            parent.setAlwaysOnTop(true);
            parent.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
            parent.setLocationRelativeTo(null);
            
            parent.pack();
            parent.setLocationRelativeTo(null);
            
            userName = JOptionPane.showInputDialog(parent, "Enter your name:", "Login", JOptionPane.QUESTION_MESSAGE);
            if (userName == null || userName.trim().isEmpty()) {
                userName = "User_" + System.currentTimeMillis() % 1000;
            }
            currentSessionId = userName + "_Default";
            parent.dispose();
        });
    }

    private void initGui() {
        guiNode.detachAllChildren();

        // FPS Tracker (Top Right)
        fpsText = new BitmapText(guiFont);
        fpsText.setSize(guiFont.getCharSet().getRenderedSize());
        fpsText.setColor(ColorRGBA.White);
        fpsText.setText("FPS: 0");
        fpsText.setLocalTranslation(settings.getWidth() - 100, settings.getHeight() - 10, 0);
        guiNode.attachChild(fpsText);

        // Selected Object Name (Top Left)
        selectedObjectNameText = new BitmapText(guiFont);
        selectedObjectNameText.setSize(guiFont.getCharSet().getRenderedSize() * 1.0f);
        selectedObjectNameText.setColor(ColorRGBA.LightGray);
        selectedObjectNameText.setText("");
        selectedObjectNameText.setLocalTranslation(10, settings.getHeight() - 10, 0);
        guiNode.attachChild(selectedObjectNameText);

        // Hotkey List (Bottom Left)
        hotkeyText = new BitmapText(guiFont);
        hotkeyText.setSize(guiFont.getCharSet().getRenderedSize() * 0.85f);
        hotkeyText.setColor(ColorRGBA.LightGray);
        String hotkeys = "HOTKEYS:\n" +
                "Left Click: Select Object\n" +
                "Arrows: Move X/Z | PGUP/PGDN: Move Up/Down\n" +
                "R/T: Rotate | F/G: Tilt | V/B: Swivel\n" +
                "Y/U: Scale Up/Down | DELETE: Remove\n" +
                "I: Import STL | TAB: Session Manager\n" +
                "L: Toggle Lock | K: Share Session\n" +
                "Right Click: Object Menu\n" +
                "WASD: Camera Move | Mouse: Camera Look";
        hotkeyText.setText(hotkeys);
        // Position at the very bottom left
        hotkeyText.setLocalTranslation(10, hotkeyText.getLineHeight() * 10 + 10, 0);
        guiNode.attachChild(hotkeyText);
    }

    private void initInput() {
        inputManager.addMapping("Select", new MouseButtonTrigger(MouseInput.BUTTON_LEFT));
        inputManager.addMapping("ContextMenu", new MouseButtonTrigger(MouseInput.BUTTON_RIGHT));
        inputManager.addMapping("MoveForward", new KeyTrigger(KeyInput.KEY_UP));
        inputManager.addMapping("MoveBackward", new KeyTrigger(KeyInput.KEY_DOWN));
        inputManager.addMapping("MoveLeft", new KeyTrigger(KeyInput.KEY_LEFT));
        inputManager.addMapping("MoveRight", new KeyTrigger(KeyInput.KEY_RIGHT));
        inputManager.addMapping("MoveUp", new KeyTrigger(KeyInput.KEY_PRIOR)); // Page Up
        inputManager.addMapping("MoveDown", new KeyTrigger(KeyInput.KEY_NEXT)); // Page Down
        inputManager.addMapping("ImportModel", new KeyTrigger(KeyInput.KEY_I));
        inputManager.addMapping("DeleteObject", new KeyTrigger(KeyInput.KEY_DELETE));
        inputManager.addMapping("RotateLeft", new KeyTrigger(KeyInput.KEY_R));
        inputManager.addMapping("RotateRight", new KeyTrigger(KeyInput.KEY_T));
        inputManager.addMapping("TiltUp", new KeyTrigger(KeyInput.KEY_G));
        inputManager.addMapping("TiltDown", new KeyTrigger(KeyInput.KEY_F));
        inputManager.addMapping("ScaleUp", new KeyTrigger(KeyInput.KEY_Y));
        inputManager.addMapping("ScaleDown", new KeyTrigger(KeyInput.KEY_U));
        inputManager.addMapping("SwivelLeft", new KeyTrigger(KeyInput.KEY_V));
        inputManager.addMapping("SwivelRight", new KeyTrigger(KeyInput.KEY_B));
        inputManager.addMapping("SwitchSession", new KeyTrigger(KeyInput.KEY_TAB));
        inputManager.addMapping("ToggleLock", new KeyTrigger(KeyInput.KEY_L));
        inputManager.addMapping("ShareSession", new KeyTrigger(KeyInput.KEY_K));

        inputManager.addListener(actionListener, "Select", "ContextMenu", "MoveForward", "MoveBackward", "MoveLeft", "MoveRight", "MoveUp", "MoveDown",
                "ImportModel", "DeleteObject", "SwitchSession", "ToggleLock", "ShareSession", "RotateLeft", "RotateRight", "TiltUp", "TiltDown", "ScaleUp", "ScaleDown",
                "SwivelLeft", "SwivelRight");
        
        // Ensure mouse is not grabbed if we want to interact with Swing
        flyCam.setDragToRotate(true);
    }

    private final ActionListener actionListener = new ActionListener() {
        @Override
        public void onAction(String name, boolean keyPressed, float tpf) {
            System.out.println("[DEBUG_LOG] Action: " + name + " Pressed: " + keyPressed);
            if (name.equals("Select") && !keyPressed) {
                pickObject();
            } else if (name.equals("ContextMenu") && !keyPressed) {
                pickObject();
                if (selectedObject != null) {
                    showContextMenu();
                }
            } else if (selectedObject != null && keyPressed) {
                float step = 0.5f;
                float rotStep = 0.1f;
                float scaleStep = 0.1f;
                Vector3f pos = selectedObject.getLocalTranslation().clone();
                
                if (name.equals("MoveForward")) pos.z -= step;
                if (name.equals("MoveBackward")) pos.z += step;
                if (name.equals("MoveLeft")) pos.x -= step;
                if (name.equals("MoveRight")) pos.x += step;
                if (name.equals("MoveUp")) pos.y += step;
                if (name.equals("MoveDown")) pos.y -= step;
                
                if (name.equals("RotateLeft")) selectedObject.rotate(0, rotStep, 0); // Yaw (side-to-side)
                if (name.equals("RotateRight")) selectedObject.rotate(0, -rotStep, 0);
                if (name.equals("TiltUp")) selectedObject.rotate(rotStep, 0, 0); // Pitch (tilt)
                if (name.equals("TiltDown")) selectedObject.rotate(-rotStep, 0, 0);
                if (name.equals("SwivelLeft")) selectedObject.rotate(0, 0, rotStep); // Roll (swivel)
                if (name.equals("SwivelRight")) selectedObject.rotate(0, 0, -rotStep);
                if (name.equals("ScaleUp")) selectedObject.scale(1.0f + scaleStep);
                if (name.equals("ScaleDown")) selectedObject.scale(1.0f - scaleStep);
                
                selectedObject.setLocalTranslation(pos);
                syncObjectTransform(selectedObject);
                updateOutlines();
            } else if (name.equals("ImportModel") && !keyPressed) {
                showFilePicker();
            } else if (name.equals("DeleteObject") && !keyPressed && selectedObject != null) {
                deleteSelectedObject();
            } else if (name.equals("SwitchSession") && !keyPressed) {
                showSessionPicker();
            } else if (name.equals("ToggleLock") && !keyPressed) {
                toggleSessionLock();
            } else if (name.equals("ShareSession") && !keyPressed) {
                showShareDialog();
            }
        }
    };

    private void showContextMenu() {
        final Spatial target = selectedObject;
        SwingUtilities.invokeLater(() -> {
            JFrame parent = new JFrame();
            parent.setAlwaysOnTop(true);
            parent.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
            parent.setTitle("Object Menu: " + target.getName());
            parent.setLayout(new java.awt.GridLayout(0, 2, 5, 5));

            JButton btnRotL = new JButton("Rotate Left (R)");
            btnRotL.addActionListener(e -> enqueue(() -> { target.rotate(0, 0.1f, 0); syncObjectTransform(target); updateOutlines(); return null; }));
            parent.add(btnRotL);

            JButton btnRotR = new JButton("Rotate Right (T)");
            btnRotR.addActionListener(e -> enqueue(() -> { target.rotate(0, -0.1f, 0); syncObjectTransform(target); updateOutlines(); return null; }));
            parent.add(btnRotR);

            JButton btnTiltU = new JButton("Tilt Up (G)");
            btnTiltU.addActionListener(e -> enqueue(() -> { target.rotate(0.1f, 0, 0); syncObjectTransform(target); updateOutlines(); return null; }));
            parent.add(btnTiltU);

            JButton btnTiltD = new JButton("Tilt Down (H)");
            btnTiltD.addActionListener(e -> enqueue(() -> { target.rotate(-0.1f, 0, 0); syncObjectTransform(target); updateOutlines(); return null; }));
            parent.add(btnTiltD);

            JButton btnSwivL = new JButton("Swivel Left (V)");
            btnSwivL.addActionListener(e -> enqueue(() -> { target.rotate(0, 0, 0.1f); syncObjectTransform(target); updateOutlines(); return null; }));
            parent.add(btnSwivL);

            JButton btnSwivR = new JButton("Swivel Right (B)");
            btnSwivR.addActionListener(e -> enqueue(() -> { target.rotate(0, 0, -0.1f); syncObjectTransform(target); updateOutlines(); return null; }));
            parent.add(btnSwivR);

            JButton btnScaleU = new JButton("Scale Up (Y)");
            btnScaleU.addActionListener(e -> enqueue(() -> { target.scale(1.1f); syncObjectTransform(target); updateOutlines(); return null; }));
            parent.add(btnScaleU);

            JButton btnScaleD = new JButton("Scale Down (U)");
            btnScaleD.addActionListener(e -> enqueue(() -> { target.scale(0.9f); syncObjectTransform(target); updateOutlines(); return null; }));
            parent.add(btnScaleD);

            JButton btnMoveU = new JButton("Move Up (PGUP)");
            btnMoveU.addActionListener(e -> enqueue(() -> { target.move(0, 0.5f, 0); syncObjectTransform(target); updateOutlines(); return null; }));
            parent.add(btnMoveU);

            JButton btnMoveD = new JButton("Move Down (PGDN)");
            btnMoveD.addActionListener(e -> enqueue(() -> { target.move(0, -0.5f, 0); syncObjectTransform(target); updateOutlines(); return null; }));
            parent.add(btnMoveD);

            JButton btnColor = new JButton("Change Color");
            btnColor.addActionListener(e -> {
                JFrame colorFrame = new JFrame("Choose Color");
                colorFrame.setAlwaysOnTop(true);
                colorFrame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
                JColorChooser colorChooser = new JColorChooser(java.awt.Color.GRAY);
                colorChooser.getSelectionModel().addChangeListener(ce -> {
                    java.awt.Color color = colorChooser.getColor();
                    float r = color.getRed() / 255f;
                    float g = color.getGreen() / 255f;
                    float b = color.getBlue() / 255f;
                    enqueue(() -> {
                        applyColor(target, r, g, b);
                        syncObjectColor(target, r, g, b);
                        return null;
                    });
                });
                colorFrame.add(colorChooser);
                colorFrame.pack();
                colorFrame.setLocationRelativeTo(parent);
                colorFrame.setVisible(true);
            });
            parent.add(btnColor);

            JButton btnName = new JButton("Set Name");
            btnName.addActionListener(e -> {
                String name = JOptionPane.showInputDialog(parent, "Enter object name:", target.getUserData("label") != null ? target.getUserData("label") : "");
                if (name != null) {
                    enqueue(() -> {
                        target.setUserData("label", name);
                        updateSelectedNameText();
                        syncObjectLabel(target, name);
                        return null;
                    });
                }
            });
            parent.add(btnName);

            JButton btnDelete = new JButton("DELETE");
            btnDelete.setForeground(java.awt.Color.RED);
            btnDelete.addActionListener(e -> {
                enqueue(() -> { deleteSelectedObject(); return null; });
                parent.dispose();
            });
            parent.add(btnDelete);

            parent.pack();
            parent.setLocationRelativeTo(null);
            parent.setVisible(true);
        });
    }

    private void applyColor(Spatial s, float r, float g, float b) {
        if (s instanceof Geometry) {
            Material mat = ((Geometry) s).getMaterial();
            if (mat.getMaterialDef().getName().contains("Lighting")) {
                mat.setColor("Diffuse", new ColorRGBA(r, g, b, 1.0f));
                mat.setColor("Ambient", new ColorRGBA(r * 0.5f, g * 0.5f, b * 0.5f, 1.0f));
            } else {
                mat.setColor("Color", new ColorRGBA(r, g, b, 1.0f));
            }
        }
    }

    private void syncObjectColor(Spatial s, float r, float g, float b) {
        Network.ObjectColorUpdate update = new Network.ObjectColorUpdate();
        update.objectId = s.getName();
        update.r = r; update.g = g; update.b = b; update.a = 1.0f;
        client.sendTCP(update);
    }

    private void syncObjectLabel(Spatial s, String label) {
        Network.ObjectLabelUpdate update = new Network.ObjectLabelUpdate();
        update.objectId = s.getName();
        update.label = label;
        client.sendTCP(update);
    }

    private void updateSelectedNameText() {
        if (selectedObjectNameText != null) {
            if (selectedObject != null) {
                String label = selectedObject.getUserData("label");
                selectedObjectNameText.setText("Selected: " + (label != null ? label : selectedObject.getName()));
            } else {
                selectedObjectNameText.setText("");
            }
        }
    }

    private void showShareDialog() {
        SwingUtilities.invokeLater(() -> {
            JFrame parent = new JFrame();
            parent.setAlwaysOnTop(true);
            parent.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
            parent.setLocationRelativeTo(null);

            parent.pack();
            parent.setLocationRelativeTo(null);

            String target = JOptionPane.showInputDialog(parent, "Enter username to share current session with:", "Share Session", JOptionPane.QUESTION_MESSAGE);
            if (target != null && !target.trim().isEmpty()) {
                Network.SessionAction share = new Network.SessionAction();
                share.sessionId = currentSessionId;
                share.type = Network.SessionAction.ActionType.SHARE;
                share.targetUser = target.trim();
                client.sendTCP(share);
            }
            parent.dispose();
        });
    }

    private void toggleSessionLock() {
        Network.SessionAction action = new Network.SessionAction();
        action.sessionId = currentSessionId;
        action.type = Network.SessionAction.ActionType.LOCK;
        client.sendTCP(action);
    }

    private void showSessionPicker() {
        SwingUtilities.invokeLater(() -> {
            try {
                JFrame parent = new JFrame();
                parent.setAlwaysOnTop(true);
                parent.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
                parent.setLocationRelativeTo(null);
                parent.pack();
                parent.setLocationRelativeTo(null);

                // We'll use a JPanel with two ComboBoxes (backups only if they exist)
                JPanel panel = new JPanel();
                boolean hasBackups = !availableBackups.isEmpty();
                panel.setLayout(new GridLayout(hasBackups ? 4 : 2, 1));

                panel.add(new JLabel("Select Session:"));
                JComboBox<String> sessionCombo = new JComboBox<>(availableSessions.toArray(new String[0]));
                if (availableSessions.contains(currentSessionId)) {
                    sessionCombo.setSelectedItem(currentSessionId);
                }
                panel.add(sessionCombo);

                JComboBox<String> backupCombo = null;
                if (hasBackups) {
                    panel.add(new JLabel("Select Backup to Restore:"));
                    backupCombo = new JComboBox<>(availableBackups.toArray(new String[0]));
                    panel.add(backupCombo);
                }

                Object[] message = {
                    panel
                };

                String[] options;
                if (hasBackups) {
                    options = new String[]{"Switch Session", "Create Session", "Save Backup", "Restore Backup", "Cancel"};
                } else {
                    options = new String[]{"Switch Session", "Create Session", "Save Backup", "Cancel"};
                }

                int result = JOptionPane.showOptionDialog(parent, message, "Session & Backup Manager",
                        JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[0]);

                if (result == 0) { // Join/Switch
                    String choice = (String) sessionCombo.getSelectedItem();
                    if (choice != null && !choice.equals(currentSessionId)) {
                        final String newSession = choice;
                        enqueue(() -> {
                            joinSession(newSession);
                            return null;
                        });
                    }
                } else if (result == 1) { // Create New
                    String newName = JOptionPane.showInputDialog(parent, "Enter new session name:");
                    if (newName != null && !newName.isEmpty()) {
                        final String newSession = newName;
                        enqueue(() -> {
                            joinSession(newSession);
                            return null;
                        });
                    }
                } else if (result == 2) { // Save Backup
                    Network.SessionAction backup = new Network.SessionAction();
                    backup.sessionId = currentSessionId;
                    backup.type = Network.SessionAction.ActionType.BACKUP;
                    client.sendTCP(backup);
                } else if (hasBackups && result == 3) { // Restore Backup
                    String bChoice = (String) backupCombo.getSelectedItem();
                    if (bChoice != null) {
                        Network.SessionAction restore = new Network.SessionAction();
                        restore.sessionId = currentSessionId;
                        restore.type = Network.SessionAction.ActionType.RESTORE;
                        restore.backupId = bChoice;
                        client.sendTCP(restore);
                    }
                }
                parent.dispose();
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }

    private void showBackupPicker(JFrame parent) {
        // Redundant as integrated into showSessionPicker
    }

    private void joinSession(String sessionId) {
        currentSessionId = sessionId;
        Network.JoinSession join = new Network.JoinSession();
        join.userName = userName;
        join.sessionId = currentSessionId;
        client.sendTCP(join);
        
        // Local cleanup - FullState from server will populate it again
        modelsNode.detachAllChildren();
        sessionObjects.clear();
        for (Spatial outline : outlines.values()) outline.removeFromParent();
        outlines.clear();
        selectedObject = null;
        updateSelectedNameText();
    }

    private void pickObject() {
        CollisionResults results = new CollisionResults();
        Vector2f mouseCoords = inputManager.getCursorPosition();
        Ray ray = new Ray(cam.getLocation(), cam.getWorldCoordinates(mouseCoords, 1f).subtractLocal(cam.getLocation()).normalizeLocal());
        modelsNode.collideWith(ray, results);

        if (results.size() > 0) {
            CollisionResult closest = results.getClosestCollision();
            selectedObject = closest.getGeometry();
            System.out.println("Selected: " + selectedObject.getName());
        } else {
            selectedObject = null;
        }
        updateSelectedNameText();
        updateOutlines();
    }

    private void updateOutlines() {
        // Remove old outlines
        for (Spatial outline : outlines.values()) {
            outline.removeFromParent();
        }
        outlines.clear();

        if (selectedObject != null) {
            // Create a wireframe outline
            Spatial outline;
            if (selectedObject instanceof Geometry) {
                Geometry geom = (Geometry) selectedObject;
                outline = new Geometry(geom.getName() + "_outline", geom.getMesh());
                Material mat = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
                mat.setColor("Color", new ColorRGBA(0, 0, 0, 0.3f)); // Translucent black
                mat.getAdditionalRenderState().setWireframe(true);
                mat.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Alpha);
                outline.setMaterial(mat);
                outline.setQueueBucket(RenderQueue.Bucket.Transparent);
            } else {
                outline = selectedObject.clone(false);
            }
            
            // Sync transform
            outline.setLocalTranslation(selectedObject.getLocalTranslation());
            outline.setLocalRotation(selectedObject.getLocalRotation());
            outline.setLocalScale(selectedObject.getLocalScale().mult(1.005f)); // Very thin offset
            
            rootNode.attachChild(outline);
            outlines.put(selectedObject.getName(), outline);
        }
    }

    private void syncObjectTransform(Spatial s) {
        Network.ObjectUpdate update = new Network.ObjectUpdate();
        update.objectId = s.getName();
        Vector3f pos = s.getLocalTranslation();
        update.x = pos.x;
        update.y = pos.y;
        update.z = pos.z;
        
        Quaternion rot = s.getLocalRotation();
        update.rotX = rot.getX();
        update.rotY = rot.getY();
        update.rotZ = rot.getZ();
        update.rotW = rot.getW();
        
        Vector3f scale = s.getLocalScale();
        update.scale = scale.x; // Assume uniform scaling for simplicity
        
        client.sendTCP(update);
    }

    private void deleteSelectedObject() {
        Network.ObjectDeletion del = new Network.ObjectDeletion();
        del.objectId = selectedObject.getName();
        client.sendTCP(del);
        selectedObject.removeFromParent();
        sessionObjects.remove(del.objectId);
        selectedObject = null;
        updateSelectedNameText();
    }

    private void showFilePicker() {
        SwingUtilities.invokeLater(() -> {
            try {
                JFrame parent = new JFrame();
                parent.setAlwaysOnTop(true);
                parent.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
                parent.setLocationRelativeTo(null);

                parent.pack();
                parent.setLocationRelativeTo(null);

                JFileChooser chooser = new JFileChooser();
                int result = chooser.showOpenDialog(parent);
                if (result == JFileChooser.APPROVE_OPTION) {
                    File file = chooser.getSelectedFile();
                    enqueue(() -> {
                        createAndSyncObject(file.getAbsolutePath());
                        return null;
                    });
                }
                parent.dispose();
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }

    private void createAndSyncObject(String path) {
        String id = "Obj_" + System.currentTimeMillis();
        Network.ObjectCreation creation = new Network.ObjectCreation();
        creation.objectId = id;
        creation.modelPath = path;
        creation.x = 0; creation.y = 0; creation.z = 0;
        creation.rotW = 1.0f;
        creation.scale = 1.0f;
        
        if (path.toLowerCase().endsWith(".stl")) {
            // Standard neutral grey for STL
            creation.r = 0.7f;
            creation.g = 0.7f;
            creation.b = 0.7f;
        } else {
            creation.r = (float)Math.random();
            creation.g = (float)Math.random();
            creation.b = (float)Math.random();
        }
        creation.a = 1.0f;
        
        // Optimistically add locally
        loadModel(creation, new Vector3f(0, 0, 0), id);
        client.sendTCP(creation);
    }

    private void initNetworking() {
        client = new Client();
        Network.register(client);
        client.start();

        client.addListener(new Listener() {
            @Override
            public void connected(Connection connection) {
                System.out.println("Connected to server!");
                // Handled after username is set in real app, but here we'll just wait or use default
                new Thread(() -> {
                    while (userName == null) { try { Thread.sleep(100); } catch (InterruptedException e) {} }
                    Network.JoinSession join = new Network.JoinSession();
                    join.userName = userName;
                    join.sessionId = currentSessionId;
                    client.sendTCP(join);
                }).start();
            }

            @Override
            public void received(Connection connection, Object object) {
                if (object instanceof Network.FullState) {
                    handleFullState((Network.FullState) object);
                } else if (object instanceof Network.ObjectUpdate) {
                    handleRemoteUpdate((Network.ObjectUpdate) object);
                } else if (object instanceof Network.ObjectCreation) {
                    handleRemoteCreation((Network.ObjectCreation) object);
                } else if (object instanceof Network.ObjectDeletion) {
                    handleRemoteDeletion((Network.ObjectDeletion) object);
                } else if (object instanceof Network.ObjectLabelUpdate) {
                    handleRemoteLabelUpdate((Network.ObjectLabelUpdate) object);
                } else if (object instanceof Network.ObjectColorUpdate) {
                    handleRemoteColorUpdate((Network.ObjectColorUpdate) object);
                } else if (object instanceof Network.SessionList) {
                    availableSessions = ((Network.SessionList) object).sessionNames;
                } else if (object instanceof Network.BackupList) {
                    availableBackups = ((Network.BackupList) object).backupNames;
                }
            }
        });

        try {
            client.connect(5000, SERVER_IP, TCP_PORT, UDP_PORT);
        } catch (IOException e) {
            System.err.println("Failed to connect: " + e.getMessage());
        }
    }

    private void handleFullState(Network.FullState state) {
        enqueue(() -> {
            modelsNode.detachAllChildren();
            sessionObjects.clear();
            for (Network.ObjectCreation obj : state.objects) {
                loadModel(obj, new Vector3f(obj.x, obj.y, obj.z), obj.objectId);
            }
            return null;
        });
    }

    private void handleRemoteUpdate(Network.ObjectUpdate update) {
        enqueue(() -> {
            Spatial s = sessionObjects.get(update.objectId);
            if (s != null) {
                s.setLocalTranslation(update.x, update.y, update.z);
                s.setLocalRotation(new Quaternion(update.rotX, update.rotY, update.rotZ, update.rotW));
                s.setLocalScale(update.scale);
            }
            return null;
        });
    }

    private void handleRemoteCreation(Network.ObjectCreation creation) {
        enqueue(() -> {
            if (!sessionObjects.containsKey(creation.objectId)) {
                loadModel(creation, new Vector3f(creation.x, creation.y, creation.z), creation.objectId);
            }
            return null;
        });
    }

    private void handleRemoteDeletion(Network.ObjectDeletion deletion) {
        enqueue(() -> {
            Spatial s = sessionObjects.remove(deletion.objectId);
            if (s != null) {
                s.removeFromParent();
                if (s == selectedObject) {
                    selectedObject = null;
                    updateSelectedNameText();
                }
                Spatial outline = outlines.remove(deletion.objectId);
                if (outline != null) outline.removeFromParent();
            }
            return null;
        });
    }

    private void handleRemoteColorUpdate(Network.ObjectColorUpdate update) {
        enqueue(() -> {
            Spatial s = sessionObjects.get(update.objectId);
            if (s != null) {
                applyColor(s, update.r, update.g, update.b);
            }
            return null;
        });
    }

    private void handleRemoteLabelUpdate(Network.ObjectLabelUpdate update) {
        enqueue(() -> {
            Spatial s = sessionObjects.get(update.objectId);
            if (s != null) {
                s.setUserData("label", update.label);
                updateSelectedNameText();
            }
            return null;
        });
    }

    private void loadModel(Network.ObjectCreation obj, Vector3f position, String id) {
        String modelPath = obj.modelPath;
        try {
            Spatial spatial;
            if (modelPath.toLowerCase().endsWith(".stl")) {
                // If it's an absolute path, we might need to remove the leading root part 
                // because FileLocator is registered with it.
                // However, AssetManager usually handles it if locators are set up correctly.
                String assetKey = modelPath;
                for (File root : File.listRoots()) {
                    String rootPath = root.getAbsolutePath();
                    if (assetKey.startsWith(rootPath)) {
                        assetKey = assetKey.substring(rootPath.length());
                        break;
                    }
                }
                
                Mesh mesh = (Mesh) assetManager.loadAsset(assetKey);
                spatial = new Geometry(id, mesh);
                // Use Lighting material for STL to show depth/facets
                Material mat = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
                mat.setBoolean("UseMaterialColors", true);
                mat.setColor("Diffuse", new ColorRGBA(obj.r, obj.g, obj.b, obj.a));
                mat.setColor("Ambient", new ColorRGBA(obj.r * 0.5f, obj.g * 0.5f, obj.b * 0.5f, obj.a));
                spatial.setMaterial(mat);
            } else {
                // Try to load as a normal jME asset
                try {
                    spatial = assetManager.loadModel(modelPath);
                    spatial.setName(id);
                } catch (Exception e) {
                    // Fallback to a box
                    Box box = new Box(0.5f, 0.5f, 0.5f);
                    spatial = new Geometry(id, box);
                    Material mat = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
                    mat.setColor("Color", new ColorRGBA(obj.r, obj.g, obj.b, obj.a));
                    spatial.setMaterial(mat);
                }
            }
            
            spatial.setUserData("label", obj.label);

            spatial.setLocalTranslation(position);
            spatial.setLocalRotation(new Quaternion(obj.rotX, obj.rotY, obj.rotZ, obj.rotW));
            spatial.setLocalScale(obj.scale);
            
            modelsNode.attachChild(spatial);
            sessionObjects.put(id, spatial);
        } catch (Exception e) {
            System.err.println("Error loading model " + modelPath + ": " + e.getMessage());
        }
    }

    @Override
    public void simpleUpdate(float tpf) {
        if (fpsText != null) {
            int fps = (int) (1f / tpf);
            fpsText.setText("FPS: " + fps);
            // Re-position in case window was resized
            fpsText.setLocalTranslation(settings.getWidth() - 100, settings.getHeight() - 10, 0);
        }
    }
}
