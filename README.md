The required dependencies for launching Pantheon are:
- Java Development Kit (JDK) 17 or higher
- Maven

To install and explore Pantheon:
1. Clone the repository: git clone https://github.com/DarkShadowNY/Capstone
2. Open the project in an IDE.
3. Reload the Maven project to download dependencies.
4. Run ServerMain.java to initialize Prometheus.
5. Run ClientMain.java (once or more) to access Orion.

Functionality of the Pantheon client includes:

- Object Manipulation: The most critical of the available functionalities is the users ability to manipulate rendered objects in a myriad of ways.
Controls available include rotation on x, y, and z axes, scaling up or down, changing colors, labeling, and six way directional movement through the space.
- Real Time Collaboration: Among the most critical functionality is the fact that multiple users in the same session at the same time will observe changes
made by any one of them near instantly. These seamless updates ensure the collaboration is fluid and that nothing experiences jumps or tears.
- Model Import: Opening the model importer allows a user to select any STL file from their local files and render it into their session.
Others can see it based on the information given to Prometheus, which Prometheus shares back to the clients. 
- Session Management: Users can open the session manager to create sessions, switch between available sessions, create backups of their current session, or restore
to a backup. They can also share their sessions with K, allowing others to join them, or lock them with L to stop other clients from receiving local object updates.
- Visuals: The hotkeys available for all of the functionalities are listed on the screen, as are the labels applied to any
objects currently selected. Objects also showcase their mesh as an unobstructive outline while selected to avoid any user confusion.
- Per-Session Authority: Users can only access specific functions of each session, depending on if they were the creator or if the session was shared with them.
The creator-only functionalities include saving and restoring backups and sharing sessions.
