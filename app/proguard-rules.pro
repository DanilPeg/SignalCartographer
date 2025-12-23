# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.

# Keep custom views
-keep class com.signalcartographer.SignalMapView { *; }

# Keep ML classes
-keep class com.signalcartographer.GaussianProcessRegressor { *; }
-keep class com.signalcartographer.MatrixUtils { *; }

