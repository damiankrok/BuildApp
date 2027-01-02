#import <Shared/Shared.h>
#import <UIKit/UIKit.h>
#import "FilamentGpu.h"

/** The one window; everything in it is the app's own Kotlin. */
@interface Scene : UIResponder <UIWindowSceneDelegate>
@property (nonatomic) UIWindow *window;
@end
@implementation Scene
- (void)scene:(UIScene *)scene willConnectToSession:(UISceneSession *)session options:(UISceneConnectionOptions *)options {
    self.window = [[UIWindow alloc] initWithWindowScene:(UIWindowScene *)scene];
    // Made once for the life of the app: a window that comes back shows the same house.
    static UIViewController *app;
    if (!app) app = [SharedApp.shared makeGraphics:[FilamentGpu new]];
    self.window.rootViewController = app;
    [self.window makeKeyAndVisible];
}
@end

@interface App : UIResponder <UIApplicationDelegate>
@end
@implementation App
- (UISceneConfiguration *)application:(UIApplication *)application configurationForConnectingSceneSession:(UISceneSession *)session options:(UISceneConnectionOptions *)options {
    UISceneConfiguration *c = [[UISceneConfiguration alloc] initWithName:nil sessionRole:session.role];
    c.delegateClass = Scene.class;
    return c;
}
@end

int main(int argc, char *argv[]) { @autoreleasepool { return UIApplicationMain(argc, argv, nil, NSStringFromClass(App.class)); } }
