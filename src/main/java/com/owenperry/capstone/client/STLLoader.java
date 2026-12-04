package com.owenperry.capstone.client;

import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetLoader;
import com.jme3.math.Vector3f;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.util.BufferUtils;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

/**
 * A simple Binary STL loader for jMonkeyEngine.
 * STL files are common in 3D printing and CAD.
 */
public class STLLoader implements AssetLoader {

    @Override
    public Object load(AssetInfo assetInfo) throws IOException {
        try (InputStream is = new BufferedInputStream(assetInfo.openStream())) {
            // STL format detection:
            // Binary STL has 80 byte header followed by 4 byte triangle count.
            // ASCII STL starts with "solid".
            
            is.mark(100);
            byte[] firstFew = new byte[80];
            int read = is.read(firstFew);
            String start = new String(firstFew, 0, Math.min(read, 5));
            
            if (start.equalsIgnoreCase("solid")) {
                is.reset();
                return loadASCII(is);
            } else {
                is.reset();
                return loadBinary(is);
            }
        }
    }

    private Mesh loadBinary(InputStream is) throws IOException {
        byte[] header = new byte[80];
        is.read(header);

        byte[] countBytes = new byte[4];
        is.read(countBytes);
        int triangleCount = ByteBuffer.wrap(countBytes).order(ByteOrder.LITTLE_ENDIAN).getInt();

        List<Vector3f> vertices = new ArrayList<>(triangleCount * 3);
        
        byte[] triangleBuffer = new byte[50];
        for (int i = 0; i < triangleCount; i++) {
            int r = is.read(triangleBuffer);
            if (r < 50) break;
            ByteBuffer bb = ByteBuffer.wrap(triangleBuffer).order(ByteOrder.LITTLE_ENDIAN);
            
            // Skip normal (12 bytes)
            bb.position(12);
            
            // Read 3 vertices
            for (int v = 0; v < 3; v++) {
                float x = bb.getFloat();
                float y = bb.getFloat();
                float z = bb.getFloat();
                vertices.add(new Vector3f(x, y, z));
            }
        }
        return createMesh(vertices);
    }

    private Mesh loadASCII(InputStream is) throws IOException {
        List<Vector3f> vertices = new ArrayList<>();
        Scanner sc = new Scanner(is);
        while (sc.hasNext()) {
            String token = sc.next();
            if (token.equalsIgnoreCase("vertex")) {
                float x = sc.nextFloat();
                float y = sc.nextFloat();
                float z = sc.nextFloat();
                vertices.add(new Vector3f(x, y, z));
            }
        }
        return createMesh(vertices);
    }

    private Mesh createMesh(List<Vector3f> vertices) {
        Mesh mesh = new Mesh();
        Vector3f[] vertArray = vertices.toArray(new Vector3f[0]);
        mesh.setBuffer(Type.Position, 3, BufferUtils.createFloatBuffer(vertArray));
        
        int[] indices = new int[vertArray.length];
        for (int i = 0; i < indices.length; i++) {
            indices[i] = i;
        }
        mesh.setBuffer(Type.Index, 3, BufferUtils.createIntBuffer(indices));
        
        // Calculate normals for lighting
        Vector3f[] normals = new Vector3f[vertArray.length];
        for (int i = 0; i < vertArray.length; i += 3) {
            Vector3f v1 = vertArray[i];
            Vector3f v2 = vertArray[i + 1];
            Vector3f v3 = vertArray[i + 2];
            Vector3f normal = v2.subtract(v1).crossLocal(v3.subtract(v1)).normalizeLocal();
            normals[i] = normal;
            normals[i + 1] = normal;
            normals[i + 2] = normal;
        }
        mesh.setBuffer(Type.Normal, 3, BufferUtils.createFloatBuffer(normals));
        
        mesh.updateBound();
        mesh.updateCounts();
        return mesh;
    }
}
