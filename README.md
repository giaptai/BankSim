## SOAPTA
> The private chat application that help someone want to internal privacy message and doesn't want to use external apps. Deployed on oracle cloud free tier with web console version, you can also use terminal to connect to the server directly (this version will release as a docker image)

### Characteristics
- Build with java core version 21 (with standard library)
- Using commands: `/msg`, `/help`, `/list` .etc to call the function like using terminal console on web version
- Send file through another file server socket helping client continue chats even file is downloading without bloking message
- Design pattern:
    - **Singleton:** only one instance `ChatHub`, `TextServer`, `FileServer` can run at the runtime
    - **Template:** both `TextServer` and `FileServer` has same behavior that receiver the connection from client so why not keep the main logic and override setting only.
    - **Builder:** instead of remembering the order when creating a instance why not use builder pattern to make make instance creating more easily (doesn't rely on order declaration of constructor anymore)
    - **Strategy:** each command (`HelpStrategy`, `ListUsersStrategy`, `PrivateMsgStrategy`, `ExitStrategy`, `FileStrategy`, `GroupStrategy`) has its own logic but use same method `execute` and is only invoked when explicity called
    - **Observer:** A middle class `ChatHub` is reponsible list of client (each client has their own notifyMesssage) so when someone want to notify or change something it will notifies to another client
    or system

### System architechure diagram

1. Overview
![overview](/media/soapta-system-design.jpg)

2. Sequences

